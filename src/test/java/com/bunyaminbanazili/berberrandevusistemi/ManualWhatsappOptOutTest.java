package com.bunyaminbanazili.berberrandevusistemi;

import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.repository.AppointmentRepository;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Elle eklenen randevuda whatsappOptOut alanının istekten alınıp randevuya yazıldığını doğrular.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "app.email-verification-required=false")
class ManualWhatsappOptOutTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Autowired
    AppointmentRepository appointmentRepository;

    String ownerToken;
    Long serviceId;
    LocalDate futureDate;
    LocalDateTime slot10_00;
    LocalDateTime slot11_00;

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

        // 3) Gelecek tarih ve saatler (mesai 09:00-19:00 içinde)
        // Yeni işletme pazar kapalı: hedef gün pazara denk gelirse pazartesiye kaydır
        futureDate = (LocalDate.now().plusDays(2).getDayOfWeek() == java.time.DayOfWeek.SUNDAY
                ? LocalDate.now().plusDays(3) : LocalDate.now().plusDays(2));
        slot10_00 = futureDate.atTime(10, 0);
        slot11_00 = futureDate.atTime(11, 0);
    }

    private String authHeader() {
        return "Bearer " + ownerToken;
    }

    private String nextPhone() {
        return "0539" + String.format("%07d", System.nanoTime() % 10_000_000L);
    }

    @Test
    void whatsappOptOut_true_gonderilince_randevuya_yazilir() throws Exception {
        String body = """
                {
                  "staffId": null,
                  "serviceIds": [%d],
                  "startTime": "%s",
                  "customerName": "Müşteri A",
                  "customerPhone": "%s",
                  "note": null,
                  "durationMinutes": 30,
                  "totalPrice": null,
                  "whatsappOptOut": true
                }
                """.formatted(serviceId, slot10_00, nextPhone());
        String resp = mvc.perform(post("/api/panel/appointments")
                        .header("Authorization", authHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        Long id = json.readTree(resp).get("id").asLong();

        Appointment saved = appointmentRepository.findById(id).orElseThrow();
        assertThat(saved.isWhatsappOptOut()).isTrue();
    }

    @Test
    void whatsappOptOut_alan_yoksa_false_olur() throws Exception {
        String body = """
                {
                  "staffId": null,
                  "serviceIds": [%d],
                  "startTime": "%s",
                  "customerName": "Müşteri B",
                  "customerPhone": "%s",
                  "note": null,
                  "durationMinutes": 30,
                  "totalPrice": null
                }
                """.formatted(serviceId, slot11_00, nextPhone());
        String resp = mvc.perform(post("/api/panel/appointments")
                        .header("Authorization", authHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        Long id = json.readTree(resp).get("id").asLong();

        Appointment saved = appointmentRepository.findById(id).orElseThrow();
        assertThat(saved.isWhatsappOptOut()).isFalse();
    }
}
