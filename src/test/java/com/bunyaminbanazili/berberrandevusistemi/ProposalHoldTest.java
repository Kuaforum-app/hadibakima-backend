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
import com.bunyaminbanazili.berberrandevusistemi.service.StaffDepartureService;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Saat değişikliği isteğinin uç durumları (17 Ara): yanıtsız istek iptal olur ve "işletme yanıt vermedi" diye
 * reddedilmez; reddedilen öneri eski saatte onaylı kalır; önerilen personel ayrılınca öneri temizlenir.
 * ProposalFlowTest kurulum biçimiyle: her test kendi işletmesini açar, uzak tarih (2031-05-xx) kullanır.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {"app.email-verification-required=false"})
class ProposalHoldTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired RequestJobs jobs;
    @Autowired AppointmentRepository appointments;
    @Autowired BusinessRepository businesses;
    @Autowired StaffRepository staffRepository;
    @Autowired StaffDepartureService departure;

    String ownerToken;
    Business business;
    Staff staff;
    Long serviceId;
    // Uzak bir gün: diğer testlerin randevularıyla karışmasın.
    final LocalDateTime base = LocalDateTime.of(2031, 5, 13, 9, 0);

    @BeforeEach
    void setup() throws Exception {
        String admin = "Bearer " + read(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"admin@test.com\",\"password\":\"admin12345\"}"))
                .andExpect(status().isOk())).get("accessToken").asText();
        String email = "proposalhold" + System.nanoTime() + "@test.com";
        long businessId = read(mvc.perform(post("/api/admin/businesses").header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"businessName\":\"Proposal Hold Kuafor\",\"ownerFullName\":\"Ali Usta\",\"ownerEmail\":\"" + email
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

    @Test
    void suresiDolanOneri_randevuIptalOlur() throws Exception {
        Appointment a = saveConfirmed(base.plusDays(1).withHour(10).withMinute(0), "Mehmet Kaya", "05321112233");
        LocalDateTime proposed = base.plusDays(1).withHour(11).withMinute(0);
        reschedule(a.getId(), proposed, null);

        JsonNode current = getPublicAppointment(a.getManageToken());
        LocalDateTime expiresAt = LocalDateTime.parse(current.get("proposalExpiresAt").asText());

        jobs.expireProposals(expiresAt.plusMinutes(1));

        Appointment reloaded = appointments.findById(a.getId()).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(AppointmentStatus.CANCELED);
        assertThat(reloaded.getRejectReason()).isEqualTo(RequestJobs.PROPOSAL_EXPIRED_REASON);
        assertThat(reloaded.getProposedStartTime()).isNull();

        // Saat gelince "işletme yanıt vermedi" diye REJECTED'a çevrilmez
        jobs.expireOverdue(reloaded.getStartTime().plusMinutes(1));

        Appointment afterOverdue = appointments.findById(a.getId()).orElseThrow();
        assertThat(afterOverdue.getStatus()).isEqualTo(AppointmentStatus.CANCELED);
    }

    @Test
    void reddedilenOneri_eskiSaatteOnayli() throws Exception {
        Appointment a = saveConfirmed(base.plusDays(1).withHour(10).withMinute(0), "Mehmet Kaya", "05321112233");
        String token = a.getManageToken();
        LocalDateTime proposed = base.plusDays(1).withHour(11).withMinute(0);
        reschedule(a.getId(), proposed, null);

        mvc.perform(post("/api/public/appointments/" + token + "/proposal/decline"))
                .andExpect(status().isOk());

        Appointment reloaded = appointments.findById(a.getId()).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(AppointmentStatus.CONFIRMED);
        assertThat(reloaded.getStartTime()).isEqualTo(base.plusDays(1).withHour(10).withMinute(0));
    }

    @Test
    void personelAyrilinca_oneriTemizlenir() throws Exception {
        String staffBody = """
                {
                  "fullName": "Veli Usta",
                  "email": "veli%d@test.com",
                  "password": "guclu-sifre-1x7",
                  "phoneNumber": "05391112248",
                  "title": "Berber",
                  "serviceIds": [%d]
                }
                """.formatted(System.nanoTime(), serviceId);
        long secondStaffId = read(mvc.perform(post("/api/owner/staff")
                        .header("Authorization", ownerToken)
                        .contentType(MediaType.APPLICATION_JSON).content(staffBody))
                .andExpect(status().isCreated())).get("id").asLong();

        Appointment a = saveConfirmed(base.plusDays(1).withHour(10).withMinute(0), "Mehmet Kaya", "05321112233");
        LocalDateTime proposed = base.plusDays(1).withHour(11).withMinute(0);
        reschedule(a.getId(), proposed, secondStaffId);

        Staff second = staffRepository.findById(secondStaffId).orElseThrow();
        departure.release(second);

        Appointment reloaded = appointments.findById(a.getId()).orElseThrow();
        // Öneri düşer; randevu ilk personelde, işletmenin İstekler listesinde (PENDING, öneri yok)
        assertThat(reloaded.getProposedStartTime()).isNull();
        assertThat(reloaded.getStatus()).isEqualTo(AppointmentStatus.PENDING);
        assertThat(reloaded.getStaff().getId()).isEqualTo(staff.getId());
    }
}
