package com.bunyaminbanazili.berberrandevusistemi;

import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.NotificationLog;
import com.bunyaminbanazili.berberrandevusistemi.notification.SubscriptionReminderJob;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.NotificationLogRepository;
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

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Paket bitiş uyarısı: 7 gün kala, yarın ve dün biten aktif işletmelere bildirim. */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {"app.email-verification-required=false"})
class SubscriptionReminderTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired SubscriptionReminderJob job;
    @Autowired BusinessRepository businesses;
    @Autowired NotificationLogRepository logs;

    Business business;
    // Uzak bir gün: diğer testlerin işletmeleriyle karışmasın.
    final LocalDate today = LocalDate.of(2033, 4, 4);

    @BeforeEach
    void setup() throws Exception {
        String admin = "Bearer " + read(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"admin@test.com\",\"password\":\"admin12345\"}"))
                .andExpect(status().isOk())).get("accessToken").asText();
        String email = "paketuyari" + System.nanoTime() + "@test.com";
        long businessId = read(mvc.perform(post("/api/admin/businesses").header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"businessName\":\"Paket Uyari Kuafor\",\"ownerFullName\":\"Ali Usta\",\"ownerEmail\":\"" + email
                        + "\",\"ownerPassword\":\"guclu-sifre-1x7\",\"ownerPhone\":\"05391112246\",\"subscriptionYears\":1}"))
                .andExpect(status().isCreated())).get("id").asLong();
        business = businesses.findById(businessId).orElseThrow();
    }

    @Test
    void yediGunKala_uyariGider() {
        endsAt(today.plusDays(7), false);
        assertThat(job.remind(today)).isGreaterThanOrEqualTo(1);
        List<NotificationLog> list = logsOf(business);
        assertThat(list).hasSize(1);
        assertThat(list.get(0).getTitle()).isEqualTo("Paketin 7 gün sonra bitiyor");
        assertThat(list.get(0).getBody()).startsWith("Son gün");
    }

    @Test
    void yarinBitiyor_denemeMetni() {
        endsAt(today.plusDays(1), true);
        job.remind(today);
        List<NotificationLog> list = logsOf(business);
        assertThat(list).hasSize(1);
        assertThat(list.get(0).getTitle()).isEqualTo("Deneme süren yarın bitiyor");
    }

    @Test
    void dunBitti_sonaErdiUyarisi() {
        endsAt(today.minusDays(1), false);
        job.remind(today);
        List<NotificationLog> list = logsOf(business);
        assertThat(list).hasSize(1);
        assertThat(list.get(0).getTitle()).isEqualTo("Paketin sona erdi");
    }

    @Test
    void digerGunlerdeSessiz() {
        endsAt(today.plusDays(3), false);
        job.remind(today);
        assertThat(logsOf(business)).isEmpty();

        business.setActive(false);
        endsAt(today.plusDays(7), false);
        job.remind(today);
        assertThat(logsOf(business)).isEmpty();
    }

    private List<NotificationLog> logsOf(Business b) {
        return logs.findAll().stream()
                .filter(n -> b.getId().equals(n.getBusinessId()) && "SUBSCRIPTION".equals(n.getType()))
                .toList();
    }

    private void endsAt(LocalDate d, boolean trial) {
        business.setSubscriptionEndsAt(d);
        business.setTrial(trial);
        business = businesses.save(business);
    }

    private JsonNode read(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }
}
