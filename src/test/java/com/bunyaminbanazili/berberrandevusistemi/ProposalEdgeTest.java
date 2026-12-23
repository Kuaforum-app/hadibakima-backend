package com.bunyaminbanazili.berberrandevusistemi;

import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentSource;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus;
import com.bunyaminbanazili.berberrandevusistemi.notification.NotificationService;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Öneri akışındaki uç durumları: mesai dışı onaylı randevuda öneri geri çekilme/reddi,
 * süresi dolmuş öneri kabul ve yeni taşıma isteği. Tarih tabanı 2031-06-10 09:00.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {"app.email-verification-required=false"})
class ProposalEdgeTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired AppointmentRepository appointments;
    @Autowired BusinessRepository businesses;
    @Autowired StaffRepository staffRepository;

    @MockitoSpyBean
    NotificationService notifications;

    String ownerToken;
    Business business;
    Staff staff;
    Long serviceId;
    final LocalDateTime base = LocalDateTime.of(2031, 6, 10, 9, 0);

    @BeforeEach
    void setup() throws Exception {
        String admin = "Bearer " + read(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"admin@test.com\",\"password\":\"admin12345\"}"))
                .andExpect(status().isOk())).get("accessToken").asText();
        String email = "proposaledge" + System.nanoTime() + "@test.com";
        long businessId = read(mvc.perform(post("/api/admin/businesses").header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"businessName\":\"Proposal Edge Kuafor\",\"ownerFullName\":\"Ali Usta\",\"ownerEmail\":\"" + email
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

    @Test
    void mesaiDisiOnayli_oneriGeriCekilince_onayliKalir() throws Exception {
        Appointment a = saveConfirmed(base.plusDays(1).withHour(3).withMinute(0), "Mehmet Kaya", "05321112233");
        reschedule(a.getId(), base.plusDays(1).withHour(11).withMinute(0), null);

        mvc.perform(delete("/api/panel/appointments/" + a.getId() + "/proposal")
                .header("Authorization", ownerToken))
                .andExpect(status().isOk());

        Appointment reloaded = appointments.findById(a.getId()).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(AppointmentStatus.CONFIRMED);
        assertThat(reloaded.getStartTime()).isEqualTo(base.plusDays(1).withHour(3).withMinute(0));
        assertThat(reloaded.getProposedStartTime()).isNull();
        assertThat(reloaded.getProposalExpiresAt()).isNull();
    }

    @Test
    void mesaiDisiOnayli_oneriReddedilince_onayliKalir() throws Exception {
        Appointment a = saveConfirmed(base.plusDays(1).withHour(3).withMinute(0), "Mehmet Kaya", "05321112233");
        String token = a.getManageToken();
        reschedule(a.getId(), base.plusDays(1).withHour(11).withMinute(0), null);

        mvc.perform(post("/api/public/appointments/" + token + "/proposal/decline"))
                .andExpect(status().isOk());

        Appointment reloaded = appointments.findById(a.getId()).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(AppointmentStatus.CONFIRMED);
    }

    @Test
    void suresiDolanKabul_isletmeyeBildirilir() throws Exception {
        Appointment a = saveConfirmed(base.plusDays(1).withHour(10).withMinute(0), "Mehmet Kaya", "05321112233");
        String token = a.getManageToken();
        reschedule(a.getId(), base.plusDays(1).withHour(11).withMinute(0), null);

        Appointment reloaded = appointments.findById(a.getId()).orElseThrow();
        reloaded.setProposalExpiresAt(LocalDateTime.of(2020, 1, 1, 0, 0));
        appointments.save(reloaded);

        mvc.perform(post("/api/public/appointments/" + token + "/proposal/accept"))
                .andExpect(status().isBadRequest());

        Appointment after = appointments.findById(a.getId()).orElseThrow();
        assertThat(after.getStatus()).isEqualTo(AppointmentStatus.CANCELED);
        verify(notifications).proposalExpired(any());
    }

    @Test
    void suresiDolanYeniSaat_isletmeyeBildirilir() throws Exception {
        Appointment a = saveConfirmed(base.plusDays(1).withHour(10).withMinute(0), "Mehmet Kaya", "05321112233");
        String token = a.getManageToken();
        reschedule(a.getId(), base.plusDays(1).withHour(11).withMinute(0), null);

        Appointment reloaded = appointments.findById(a.getId()).orElseThrow();
        reloaded.setProposalExpiresAt(LocalDateTime.of(2020, 1, 1, 0, 0));
        appointments.save(reloaded);

        mvc.perform(post("/api/public/appointments/" + token + "/reschedule")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"startTime\":\"2031-06-11T12:00:00\"}"))
                .andExpect(status().isBadRequest());

        Appointment after = appointments.findById(a.getId()).orElseThrow();
        assertThat(after.getStatus()).isEqualTo(AppointmentStatus.CANCELED);
        verify(notifications).proposalExpired(any());
    }
}
