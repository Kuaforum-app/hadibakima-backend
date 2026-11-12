package com.bunyaminbanazili.berberrandevusistemi;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Randevu zamanlama kuralları: gelecekteki randevu COMPLETED/NO_SHOW yapılamaz.
 * AppointmentFlowRulesTest ile aynı anotasyon ve yardımcı yapı kullanılır.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties",
        properties = {
                "app.email-verification-required=false",
                "app.max-active-bookings-per-phone=3",
                "app.booking-window-days=60",
                "app.cancel-min-hours=2",
                "app.sms.reminder-hours-before=3"
        })
class AppointmentStatusTimingTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    String ownerToken;
    String businessSlug;
    Long ownerStaffId;
    Long serviceId;
    LocalDate futureDate;
    LocalDateTime slot10_00;
    int phoneCounter = 0;

    @BeforeEach
    void setup() throws Exception {
        // 1) İşletme kaydı (benzersiz e-posta)
        String email = "owner" + System.nanoTime() + "@test.com";
        String regBody = """
                {
                  "businessName": "Test Berber",
                  "fullName": "Ahmet Usta",
                  "email": "%s",
                  "password": "guclu-sifre-1x7",
                  "phoneNumber": "05391112233"
                }
                """.formatted(email);
        JsonNode reg = json.readTree(mvc.perform(post("/api/auth/register-business")
                        .contentType(MediaType.APPLICATION_JSON).content(regBody))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        ownerToken = reg.get("accessToken").asText();
        businessSlug = reg.get("businessSlug").asText();
        ownerStaffId = reg.get("staffId").asLong();

        // 2) Hizmet oluştur (POST /api/owner/services)
        String svcBody = """
                {
                  "name": "Saç Kesimi",
                  "description": "Test hizmeti",
                  "price": 300.00,
                  "durationMinutes": 30,
                  "sortOrder": 0
                }
                """;
        JsonNode svc = json.readTree(mvc.perform(post("/api/owner/services")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON).content(svcBody))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        serviceId = svc.get("id").asLong();

        // 3) Gelecek tarih ve saat (mesai 09:00-19:00 içinde)
        // Yeni işletme pazar kapalı: hedef gün pazara denk gelirse pazartesiye kaydır (test haftanın gününe bağlı kalmasın)
        futureDate = (LocalDate.now().plusDays(2).getDayOfWeek() == java.time.DayOfWeek.SUNDAY ? LocalDate.now().plusDays(3) : LocalDate.now().plusDays(2));
        slot10_00 = futureDate.atTime(10, 0);
    }

    private String authHeader() {
        return "Bearer " + ownerToken;
    }

    private String createManualAppointment(LocalDateTime start, Integer duration, String customerName, String phone) throws Exception {
        String body = """
                {
                  "staffId": null,
                  "serviceIds": [%d],
                  "startTime": "%s",
                  "customerName": "%s",
                  "customerPhone": "%s",
                  "note": null,
                  "durationMinutes": %d,
                  "totalPrice": null
                }
                """.formatted(serviceId, start, customerName, phone, duration);
        String resp = mvc.perform(post("/api/panel/appointments")
                        .header("Authorization", authHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return json.readTree(resp).get("id").asText();
    }

    private Long findAppointmentIdByCustomerName(String customerName) throws Exception {
        String resp = mvc.perform(get("/api/panel/appointments")
                        .header("Authorization", authHeader())
                        .param("from", futureDate.toString())
                        .param("to", futureDate.toString()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        JsonNode list = json.readTree(resp);
        for (JsonNode a : list) {
            if (customerName.equals(a.get("customerName").asText())) {
                return a.get("id").asLong();
            }
        }
        throw new IllegalStateException("Randevu bulunamadı: " + customerName);
    }

    private String nextPhone() {
        return "0532" + String.format("%07d", ++phoneCounter);
    }

    private JsonNode updateStatus(Long appointmentId, String status) throws Exception {
        String body = "{\"status\": \"" + status + "\"}";
        String resp = mvc.perform(patch("/api/panel/appointments/" + appointmentId + "/status")
                        .header("Authorization", authHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andReturn().getResponse().getContentAsString();
        return json.readTree(resp);
    }

    @Test
    void future_confirmed_appointment_cannot_be_marked_completed() throws Exception {
        // Gelecekteki onaylı randevu oluştur
        String apptIdStr = createManualAppointment(slot10_00, 30, "Müşteri A", nextPhone());
        Long apptId = Long.valueOf(apptIdStr);

        // COMPLETED yapmayı dene -> 400
        mvc.perform(patch("/api/panel/appointments/" + apptId + "/status")
                        .header("Authorization", authHeader())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\": \"COMPLETED\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void future_confirmed_appointment_cannot_be_marked_no_show() throws Exception {
        // Gelecekteki onaylı randevu oluştur
        String apptIdStr = createManualAppointment(slot10_00, 30, "Müşteri B", nextPhone());
        Long apptId = Long.valueOf(apptIdStr);

        // NO_SHOW yapmayı dene -> 400
        mvc.perform(patch("/api/panel/appointments/" + apptId + "/status")
                        .header("Authorization", authHeader())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\": \"NO_SHOW\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void future_confirmed_appointment_can_be_canceled() throws Exception {
        // Gelecekteki onaylı randevu oluştur
        String apptIdStr = createManualAppointment(slot10_00, 30, "Müşteri C", nextPhone());
        Long apptId = Long.valueOf(apptIdStr);

        // CANCELED yap -> 200
        JsonNode result = updateStatus(apptId, "CANCELED");
        assertThat(result.get("status").asText()).isEqualTo("CANCELED");
        assertThat(result.get("id").asLong()).isEqualTo(apptId);
    }
}
