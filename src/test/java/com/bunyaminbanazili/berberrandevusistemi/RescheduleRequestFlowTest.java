package com.bunyaminbanazili.berberrandevusistemi;

import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentSource;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus;
import com.bunyaminbanazili.berberrandevusistemi.notification.RequestJobs;
import com.bunyaminbanazili.berberrandevusistemi.repository.AppointmentRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.StaffRepository;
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
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Müşteri kendi saat seçimi (customer reschedule) akışı uçtan uca entegrasyon testleri.
 * ProposalFlowTest kurulum kalıbıyla: her test kendi işletmesini açar, uzak tarih (2031-05-xx) kullanır.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {"app.email-verification-required=false", "app.booking-window-days=3650"})
class RescheduleRequestFlowTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired RequestJobs jobs;
    @Autowired AppointmentRepository appointments;
    @Autowired BusinessRepository businesses;
    @Autowired StaffRepository staffRepository;

    String ownerToken;
    Business business;
    Staff staff;
    Long serviceId;
    // Uzak bir gün: diğer testlerin randevularıyla karışmasın.
    final LocalDateTime base = LocalDateTime.of(2031, 5, 15, 9, 0);

    @BeforeEach
    void setup() throws Exception {
        String admin = "Bearer " + read(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"admin@test.com\",\"password\":\"admin12345\"}"))
                .andExpect(status().isOk())).get("accessToken").asText();
        String email = "reschedule" + System.nanoTime() + "@test.com";
        long businessId = read(mvc.perform(post("/api/admin/businesses").header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"businessName\":\"Reschedule Test Kuafor\",\"ownerFullName\":\"Ali Usta\",\"ownerEmail\":\"" + email
                        + "\",\"ownerPassword\":\"guclu-sifre-1x7\",\"ownerPhone\":\"05391112248\",\"subscriptionYears\":1}"))
                .andExpect(status().isCreated())).get("id").asLong();
        ownerToken = "Bearer " + read(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"guclu-sifre-1x7\"}"))
                .andExpect(status().isOk())).get("accessToken").asText();
        business = businesses.findById(businessId).orElseThrow();
        staff = staffRepository.findByBusinessIdOrderBySortOrderAscIdAsc(businessId).get(0);

        // Hizmet oluştur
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
                        .header("Authorization", ownerToken)
                        .contentType(MediaType.APPLICATION_JSON).content(svcBody))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        serviceId = svc.get("id").asLong();
    }

    private JsonNode read(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private Appointment saveConfirmed(LocalDateTime start, String customerName, String phone) {
        Appointment a = new Appointment();
        a.setBusiness(business);
        a.setStaff(staff);
        a.setCustomerName(customerName);
        a.setCustomerPhone(phone);
        a.setStartTime(start.truncatedTo(ChronoUnit.MINUTES));
        a.setEndTime(start.plusMinutes(30));
        a.setDurationMinutes(30);
        a.setTotalPrice(new BigDecimal("300"));
        a.setStatus(AppointmentStatus.CONFIRMED);
        a.setSource(AppointmentSource.MANUAL);
        a.setManageToken(UUID.randomUUID().toString().replace("-", ""));
        return appointments.save(a);
    }

    private String createPublicAppointment(LocalDateTime start, Long staffId, String customerName, String phone) throws Exception {
        String staffPart = staffId != null ? "\"staffId\": " + staffId + "," : "\"staffId\": null,";
        String body = """
                {
                  %s
                  "serviceIds": [%d],
                  "startTime": "%s",
                  "customerName": "%s",
                  "customerPhone": "%s",
                  "note": "Test notu"
                }
                """.formatted(staffPart, serviceId, start, customerName, phone);
        String resp = mvc.perform(post("/api/public/businesses/" + business.getSlug() + "/appointments")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return json.readTree(resp).get("manageToken").asText();
    }

    private JsonNode reschedule(Long appointmentId, LocalDateTime newStart, Long staffId) throws Exception {
        String staffPart = staffId != null ? ",\"staffId\": " + staffId : "";
        String body = """
                {
                  "startTime": "%s"%s
                }
                """.formatted(newStart, staffPart);
        String resp = mvc.perform(patch("/api/panel/appointments/" + appointmentId + "/reschedule")
                        .header("Authorization", ownerToken)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andReturn().getResponse().getContentAsString();
        return json.readTree(resp);
    }

    private JsonNode getPublicAppointment(String token) throws Exception {
        String resp = mvc.perform(get("/api/public/appointments/" + token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(resp);
    }

    private JsonNode acceptProposal(String token) throws Exception {
        String resp = mvc.perform(post("/api/public/appointments/" + token + "/proposal/accept"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(resp);
    }

    private JsonNode declineProposal(String token) throws Exception {
        String resp = mvc.perform(post("/api/public/appointments/" + token + "/proposal/decline"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(resp);
    }

    private JsonNode cancelProposal(Long appointmentId) throws Exception {
        String resp = mvc.perform(delete("/api/panel/appointments/" + appointmentId + "/proposal")
                        .header("Authorization", ownerToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(resp);
    }

    private JsonNode customerReschedule(String token, LocalDateTime newStart) throws Exception {
        String body = """
                {
                  "startTime": "%s"
                }
                """.formatted(newStart);
        String resp = mvc.perform(post("/api/public/appointments/" + token + "/reschedule")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andReturn().getResponse().getContentAsString();
        return json.readTree(resp);
    }

    @Test
    void onayliRandevuyaOneri_panelCevabindaStatusPending_eskiSaatBaskaMusteriyeAcik() throws Exception {
        // Onaylı randevu: 10:00-10:30
        Appointment a = saveConfirmed(base.plusDays(1).withHour(10).withMinute(0), "Mehmet Kaya", "05321112233");
        String token = a.getManageToken();

        // İşletme 11:00 önerir
        LocalDateTime proposed = base.plusDays(1).withHour(11).withMinute(0);
        JsonNode moved = reschedule(a.getId(), proposed, null);

        // Panel cevabında status PENDING olmalı
        assertThat(moved.get("status").asText()).isEqualTo("PENDING");
        assertThat(moved.get("proposedStartTime").asText()).contains("11:00:00");
        assertThat(moved.get("startTime").asText()).contains("10:00:00"); // eski saat değişmez

        // Eski saat (10:00) artık boş olmalı: başka bir müşteri online istek atabilir
        String token2 = createPublicAppointment(base.plusDays(1).withHour(10).withMinute(0), staff.getId(), "Ayşe Yılmaz", "05329998877");
        JsonNode appt2 = getPublicAppointment(token2);
        assertThat(appt2.get("status").asText()).isEqualTo("PENDING");

        // İşletme bu yeni isteği onaylayabilir
        String approved = mvc.perform(patch("/api/panel/appointments/" + appointments.findByManageToken(token2).orElseThrow().getId() + "/approve")
                        .header("Authorization", ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"durationMinutes\": 30}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(json.readTree(approved).get("status").asText()).isEqualTo("CONFIRMED");
    }

    @Test
    void musteriProposalAccept_yeniSaatleConfirmed() throws Exception {
        Appointment a = saveConfirmed(base.plusDays(1).withHour(10).withMinute(0), "Mehmet Kaya", "05321112233");
        String token = a.getManageToken();
        LocalDateTime proposed = base.plusDays(1).withHour(11).withMinute(0);
        reschedule(a.getId(), proposed, null);

        JsonNode accepted = acceptProposal(token);

        assertThat(accepted.get("status").asText()).isEqualTo("CONFIRMED");
        assertThat(accepted.get("startTime").asText()).contains("11:00:00");
        assertThat(accepted.path("proposedStartTime").isNull()).isTrue();
    }

    @Test
    void musteriCustomerReschedule_ucuncuBosSaat_secerPendingOneriTemizlenir() throws Exception {
        Appointment a = saveConfirmed(base.plusDays(1).withHour(10).withMinute(0), "Mehmet Kaya", "05321112233");
        String token = a.getManageToken();
        LocalDateTime proposed = base.plusDays(1).withHour(11).withMinute(0);
        reschedule(a.getId(), proposed, null);

        // Müşteri 12:00'yi seçer (boş olduğunu varsayıyoruz)
        LocalDateTime third = base.plusDays(1).withHour(12).withMinute(0);
        JsonNode rescheduled = customerReschedule(token, third);

        assertThat(rescheduled.get("status").asText()).isEqualTo("PENDING");
        assertThat(rescheduled.get("startTime").asText()).contains("12:00:00");
        assertThat(rescheduled.path("proposedStartTime").isNull()).isTrue();
        assertThat(rescheduled.path("proposedEndTime").isNull()).isTrue();
        assertThat(rescheduled.path("proposalExpiresAt").isNull()).isTrue();
    }

    @Test
    void customerReschedule_doluSaate_409_oneriHalaDurur() throws Exception {
        Appointment a = saveConfirmed(base.plusDays(1).withHour(10).withMinute(0), "Mehmet Kaya", "05321112233");
        String token = a.getManageToken();
        LocalDateTime proposed = base.plusDays(1).withHour(11).withMinute(0);
        reschedule(a.getId(), proposed, null);

        // 11:00'e başka bir onaylı randevu yaz (çakışma yarat)
        Appointment conflicting = new Appointment();
        conflicting.setBusiness(business);
        conflicting.setStaff(staff);
        conflicting.setCustomerName("Başka Müşteri");
        conflicting.setCustomerPhone("05329998877");
        conflicting.setStartTime(proposed);
        conflicting.setEndTime(proposed.plusMinutes(30));
        conflicting.setDurationMinutes(30);
        conflicting.setTotalPrice(new BigDecimal("300"));
        conflicting.setStatus(AppointmentStatus.CONFIRMED);
        conflicting.setSource(AppointmentSource.MANUAL);
        conflicting.setManageToken(UUID.randomUUID().toString().replace("-", ""));
        appointments.save(conflicting);

        // Müşteri 11:00'i seçmeye çalışır -> 409
        mvc.perform(post("/api/public/appointments/" + token + "/reschedule")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"startTime\": \"" + proposed + "\" }"))
                .andExpect(status().isConflict());

        // Öneri hala durmalı
        JsonNode after = getPublicAppointment(token);
        assertThat(after.get("proposedStartTime").asText()).contains("11:00:00");
    }

    @Test
    void customerReschedule_oneriYokken_400() throws Exception {
        // Onaylı randevu ama öneri YOK
        Appointment a = saveConfirmed(base.plusDays(1).withHour(10).withMinute(0), "Mehmet Kaya", "05321112233");
        String token = a.getManageToken();

        mvc.perform(post("/api/public/appointments/" + token + "/reschedule")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"startTime\": \"" + base.plusDays(1).withHour(12).withMinute(0) + "\" }"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void declineProposal_eskiSaatBossa_confirmedEskiSaatte() throws Exception {
        Appointment a = saveConfirmed(base.plusDays(1).withHour(10).withMinute(0), "Mehmet Kaya", "05321112233");
        String token = a.getManageToken();
        LocalDateTime proposed = base.plusDays(1).withHour(11).withMinute(0);
        reschedule(a.getId(), proposed, null);

        JsonNode declined = declineProposal(token);

        assertThat(declined.get("status").asText()).isEqualTo("CONFIRMED");
        assertThat(declined.get("startTime").asText()).contains("10:00:00");
        assertThat(declined.path("proposedStartTime").isNull()).isTrue();
    }

    @Test
    void cancelProposal_paneldenIptal_eskiSaatBossa_confirmedEskiSaatte() throws Exception {
        Appointment a = saveConfirmed(base.plusDays(1).withHour(10).withMinute(0), "Mehmet Kaya", "05321112233");
        LocalDateTime proposed = base.plusDays(1).withHour(11).withMinute(0);
        reschedule(a.getId(), proposed, null);

        JsonNode cancelled = cancelProposal(a.getId());

        assertThat(cancelled.get("status").asText()).isEqualTo("CONFIRMED");
        assertThat(cancelled.get("startTime").asText()).contains("10:00:00");
        assertThat(cancelled.path("proposedStartTime").isNull()).isTrue();
    }
}
