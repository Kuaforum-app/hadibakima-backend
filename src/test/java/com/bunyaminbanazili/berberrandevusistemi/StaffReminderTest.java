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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Onaylı randevudan 2 saat önce personel hatırlatması ve "müşteriye hatırlattım" işareti. */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {"app.email-verification-required=false"})
class StaffReminderTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired RequestJobs jobs;
    @Autowired AppointmentRepository appointments;
    @Autowired BusinessRepository businesses;
    @Autowired StaffRepository staffRepository;

    String owner;
    Business business;
    Staff staff;
    // Uzak bir gün: diğer testlerin randevularıyla karışmasın.
    final LocalDateTime now = LocalDateTime.of(2031, 3, 10, 9, 0);

    @BeforeEach
    void setup() throws Exception {
        String admin = "Bearer " + read(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"admin@test.com\",\"password\":\"admin12345\"}"))
                .andExpect(status().isOk())).get("accessToken").asText();
        String email = "hatirlat" + System.nanoTime() + "@test.com";
        long businessId = read(mvc.perform(post("/api/admin/businesses").header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"businessName\":\"Hatirlatma Kuafor\",\"ownerFullName\":\"Ali Usta\",\"ownerEmail\":\"" + email
                        + "\",\"ownerPassword\":\"guclu-sifre-1x7\",\"ownerPhone\":\"05391112246\",\"subscriptionYears\":1}"))
                .andExpect(status().isCreated())).get("id").asLong();
        owner = "Bearer " + read(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"guclu-sifre-1x7\"}"))
                .andExpect(status().isOk())).get("accessToken").asText();
        business = businesses.findById(businessId).orElseThrow();
        staff = staffRepository.findByBusinessIdOrderBySortOrderAscIdAsc(businessId).get(0);
    }

    @Test
    void confirmedAppointment_remindedOnceTwoHoursBefore_andAgainAfterReschedule() throws Exception {
        Appointment a = save(now.plusMinutes(115), AppointmentStatus.CONFIRMED);
        Appointment tooClose = save(now.plusMinutes(30), AppointmentStatus.CONFIRMED);
        Appointment pending = save(now.plusMinutes(118), AppointmentStatus.PENDING);

        assertThat(jobs.remindUpcoming(now)).isEqualTo(1);
        assertThat(appointments.findById(a.getId()).orElseThrow().getStaffReminderFor()).isEqualTo(a.getStartTime());
        assertThat(appointments.findById(tooClose.getId()).orElseThrow().getStaffReminderFor()).isNull();
        assertThat(appointments.findById(pending.getId()).orElseThrow().getStaffReminderFor()).isNull();

        // Bildirim günlük kayda düştü; işletme bugünün listesinde görür.
        mvc.perform(get("/api/panel/notifications").header("Authorization", owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].type").value("REMINDER"))
                .andExpect(jsonPath("$[0].title").value("10:55 · Mehmet K."))
                .andExpect(jsonPath("$[0].appointmentId").value(a.getId()))
                .andExpect(jsonPath("$[0].state").value("ACTION"))
                .andExpect(jsonPath("$[0].stateLabel").value("Müşteriye hatırlat"));

        // İşletme WhatsApp'tan hatırlattı: kayıt hallolanlara geçer.
        mvc.perform(post("/api/panel/appointments/" + a.getId() + "/reminded").header("Authorization", owner))
                .andExpect(status().isOk());
        mvc.perform(get("/api/panel/notifications").header("Authorization", owner))
                .andExpect(jsonPath("$[0].state").value("DONE"))
                .andExpect(jsonPath("$[0].stateLabel").value("Hatırlatma gönderildi"));

        // İkinci tur aynı randevuya tekrar göndermez.
        assertThat(jobs.remindUpcoming(now.plusMinutes(1))).isZero();

        // Saat değişince (taşıma) yeni saat için yeniden gönderilir.
        Appointment moved = appointments.findById(a.getId()).orElseThrow();
        moved.setStartTime(now.plusHours(5));
        moved.setEndTime(now.plusHours(5).plusMinutes(30));
        appointments.save(moved);
        assertThat(jobs.remindUpcoming(now.plusHours(3).plusMinutes(5))).isEqualTo(1);
    }

    @Test
    void markReminded_setsCustomerRemindedAt_onlyForConfirmed() throws Exception {
        Appointment a = save(now.plusDays(1), AppointmentStatus.CONFIRMED);
        mvc.perform(post("/api/panel/appointments/" + a.getId() + "/reminded").header("Authorization", owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customerRemindedAt").isNotEmpty());

        Appointment p = save(now.plusDays(1).plusHours(2), AppointmentStatus.PENDING);
        mvc.perform(post("/api/panel/appointments/" + p.getId() + "/reminded").header("Authorization", owner))
                .andExpect(status().isBadRequest());
    }

    private Appointment save(LocalDateTime start, AppointmentStatus status) {
        Appointment a = new Appointment();
        a.setBusiness(business);
        a.setStaff(staff);
        a.setCustomerName("Mehmet Kaya");
        a.setStartTime(start.truncatedTo(ChronoUnit.MINUTES));
        a.setEndTime(start.plusMinutes(30));
        a.setDurationMinutes(30);
        a.setTotalPrice(new BigDecimal("300"));
        a.setStatus(status);
        a.setSource(AppointmentSource.MANUAL);
        a.setManageToken(UUID.randomUUID().toString().replace("-", ""));
        return appointments.save(a);
    }

    private JsonNode read(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }
}
