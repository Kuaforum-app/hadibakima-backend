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
 * Saat önerisi (proposal) akışı uçtan uca entegrasyon testleri.
 * StaffReminderTest kurulum biçimiyle: her test kendi işletmesini açar, uzak tarih (2031-04-xx) kullanır.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {"app.email-verification-required=false"})
class ProposalFlowTest {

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
    final LocalDateTime base = LocalDateTime.of(2031, 4, 15, 9, 0);

    @BeforeEach
    void setup() throws Exception {
        String admin = "Bearer " + read(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"admin@test.com\",\"password\":\"admin12345\"}"))
                .andExpect(status().isOk())).get("accessToken").asText();
        String email = "proposal" + System.nanoTime() + "@test.com";
        long businessId = read(mvc.perform(post("/api/admin/businesses").header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"businessName\":\"Proposal Test Kuafor\",\"ownerFullName\":\"Ali Usta\",\"ownerEmail\":\"" + email
                        + "\",\"ownerPassword\":\"guclu-sifre-1x7\",\"ownerPhone\":\"05391112247\",\"subscriptionYears\":1}"))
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

    private JsonNode getPanelAvailability(LocalDateTime date, int durationMinutes, Long staffId) throws Exception {
        String resp = mvc.perform(get("/api/panel/availability")
                        .header("Authorization", ownerToken)
                        .param("date", date.toLocalDate().toString())
                        .param("durationMinutes", String.valueOf(durationMinutes))
                        .param("staffId", staffId.toString()))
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

    @Test
    void telefonluConfirmed_rescheduleYeniSaat_oneriOlusur() throws Exception {
        Appointment a = saveConfirmed(base.plusDays(1).withHour(10).withMinute(0), "Mehmet Kaya", "05321112233");
        String token = a.getManageToken();

        LocalDateTime newStart = base.plusDays(1).withHour(11).withMinute(0);
        JsonNode moved = reschedule(a.getId(), newStart, null);

        assertThat(moved.get("startTime").asText()).contains("10:00:00");
        assertThat(moved.get("proposedStartTime").asText()).contains("11:00:00");
        assertThat(moved.get("proposedEndTime").asText()).contains("11:30:00");
        assertThat(moved.get("proposalExpiresAt")).isNotNull();
        assertThat(moved.get("proposedStaffId").asLong()).isEqualTo(staff.getId());
        // İşletme öneriyi WhatsApp'tan bu linkle gönderir
        assertThat(moved.get("manageUrl").asText()).endsWith("/r/" + token);
    }

    @Test
    void telefonsuzConfirmed_rescheduleDogruTasir() throws Exception {
        Appointment a = saveConfirmed(base.plusDays(1).withHour(10).withMinute(0), "Ayşe Yılmaz", null);
        String token = a.getManageToken();

        LocalDateTime newStart = base.plusDays(1).withHour(11).withMinute(0);
        JsonNode moved = reschedule(a.getId(), newStart, null);

        assertThat(moved.get("startTime").asText()).contains("11:00:00");
        assertThat(moved.path("proposedStartTime").isNull()).isTrue();
        assertThat(moved.path("proposedEndTime").isNull()).isTrue();
        assertThat(moved.path("proposalExpiresAt").isNull()).isTrue();
    }

    @Test
    void oneriVarkenIkinciReschedule_409() throws Exception {
        Appointment a = saveConfirmed(base.plusDays(1).withHour(10).withMinute(0), "Mehmet Kaya", "05321112233");
        LocalDateTime newStart1 = base.plusDays(1).withHour(11).withMinute(0);
        reschedule(a.getId(), newStart1, null);

        LocalDateTime newStart2 = base.plusDays(1).withHour(12).withMinute(0);
        mvc.perform(patch("/api/panel/appointments/" + a.getId() + "/reschedule")
                        .header("Authorization", ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"startTime\": \"" + newStart2 + "\" }"))
                .andExpect(status().isConflict());
    }

    @Test
    void onerilenSaatAvailabilityListesindeYok() throws Exception {
        Appointment a = saveConfirmed(base.plusDays(1).withHour(10).withMinute(0), "Mehmet Kaya", "05321112233");
        LocalDateTime proposed = base.plusDays(1).withHour(11).withMinute(0);
        reschedule(a.getId(), proposed, null);

        // Panel boş saatleri: ["09:00:00", "09:30:00", ...]. Önerilen 11:00 dolu sayılmalı, gün yine de boş değil.
        JsonNode slots = json.readTree(mvc.perform(get("/api/panel/availability")
                        .param("date", proposed.toLocalDate().toString())
                        .param("durationMinutes", "30")
                        .param("staffId", String.valueOf(staff.getId()))
                        .header("Authorization", ownerToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(slots.size()).isGreaterThan(0);
        boolean found = false;
        for (JsonNode s : slots) {
            if (s.asText().startsWith("11:00")) {
                found = true;
                break;
            }
        }
        assertThat(found).isFalse();
    }

    @Test
    void acceptProposal_onaylandiYeniSaat() throws Exception {
        Appointment a = saveConfirmed(base.plusDays(1).withHour(10).withMinute(0), "Mehmet Kaya", "05321112233");
        String token = a.getManageToken();
        LocalDateTime proposed = base.plusDays(1).withHour(11).withMinute(0);
        reschedule(a.getId(), proposed, null);

        JsonNode accepted = acceptProposal(token);

        assertThat(accepted.get("startTime").asText()).contains("11:00:00");
        assertThat(accepted.path("proposedStartTime").isNull()).isTrue();
        assertThat(accepted.path("proposedEndTime").isNull()).isTrue();
        assertThat(accepted.path("proposalExpiresAt").isNull()).isTrue();
    }

    @Test
    void declineProposal_eskiSaatteKaldi() throws Exception {
        Appointment a = saveConfirmed(base.plusDays(1).withHour(10).withMinute(0), "Mehmet Kaya", "05321112233");
        String token = a.getManageToken();
        LocalDateTime proposed = base.plusDays(1).withHour(11).withMinute(0);
        reschedule(a.getId(), proposed, null);

        JsonNode declined = declineProposal(token);

        assertThat(declined.get("startTime").asText()).contains("10:00:00");
        assertThat(declined.path("proposedStartTime").isNull()).isTrue();
        assertThat(declined.path("proposedEndTime").isNull()).isTrue();
        assertThat(declined.path("proposalExpiresAt").isNull()).isTrue();
    }

    @Test
    void cancelProposal_paneldenIptal() throws Exception {
        Appointment a = saveConfirmed(base.plusDays(1).withHour(10).withMinute(0), "Mehmet Kaya", "05321112233");
        LocalDateTime proposed = base.plusDays(1).withHour(11).withMinute(0);
        reschedule(a.getId(), proposed, null);

        JsonNode cancelled = cancelProposal(a.getId());

        assertThat(cancelled.path("proposedStartTime").isNull()).isTrue();
        assertThat(cancelled.path("proposedEndTime").isNull()).isTrue();
        assertThat(cancelled.path("proposalExpiresAt").isNull()).isTrue();
    }

    @Test
    void expireProposals_jobTemizler() throws Exception {
        Appointment a = saveConfirmed(base.plusDays(1).withHour(10).withMinute(0), "Mehmet Kaya", "05321112233");
        LocalDateTime proposed = base.plusDays(1).withHour(11).withMinute(0);
        reschedule(a.getId(), proposed, null);

        // proposalExpiresAt'i al
        JsonNode current = getPublicAppointment(a.getManageToken());
        LocalDateTime expiresAt = LocalDateTime.parse(current.get("proposalExpiresAt").asText());

        // Süre dolduktan 1 dk sonra job'ı çalıştır (aynı veritabanında başka testlerin önerileri de düşebilir)
        int count = jobs.expireProposals(expiresAt.plusMinutes(1));
        assertThat(count).isGreaterThanOrEqualTo(1);

        // Repository'den oku: öneri null
        Appointment reloaded = appointments.findById(a.getId()).orElseThrow();
        assertThat(reloaded.getProposedStartTime()).isNull();
        assertThat(reloaded.getProposedEndTime()).isNull();
        assertThat(reloaded.getProposalExpiresAt()).isNull();
    }

    @Test
    void acceptProposal_cakisma_409_veOneriDusur() throws Exception {
        Appointment a = saveConfirmed(base.plusDays(1).withHour(10).withMinute(0), "Mehmet Kaya", "05321112233");
        String token = a.getManageToken();
        LocalDateTime proposed = base.plusDays(1).withHour(11).withMinute(0);
        reschedule(a.getId(), proposed, null);

        // Aynı personele önerilen saate başka CONFIRMED randevu yaz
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

        // Accept -> 409
        mvc.perform(post("/api/public/appointments/" + token + "/proposal/accept"))
                .andExpect(status().isConflict());

        // GET /api/public/appointments/{token} -> proposedStartTime null
        JsonNode after = getPublicAppointment(token);
        assertThat(after.path("proposedStartTime").isNull()).isTrue();
        assertThat(after.path("proposedEndTime").isNull()).isTrue();
        assertThat(after.path("proposalExpiresAt").isNull()).isTrue();
    }
}
