package com.bunyaminbanazili.berberrandevusistemi.billing;

import com.bunyaminbanazili.berberrandevusistemi.entity.CardSubscription;
import com.bunyaminbanazili.berberrandevusistemi.enums.BillingPeriod;
import com.bunyaminbanazili.berberrandevusistemi.enums.CardSubscriptionStatus;
import com.bunyaminbanazili.berberrandevusistemi.enums.SubscriptionPlan;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Yönetim paneli işletme yanıtındaki kart aboneliği durumu. */
class AdminCardStatusTest extends CardSubscriptionTestBase {

    @Autowired EntityManagerFactory emf;

    private JsonNode list() throws Exception {
        return read(mvc.perform(get("/api/admin/businesses").header("Authorization", admin))
                .andExpect(status().isOk()));
    }

    private JsonNode row() throws Exception {
        for (JsonNode n : list()) {
            if (n.path("id").asLong() == businessId) {
                return n;
            }
        }
        throw new AssertionError("İşletme satırı bulunamadı");
    }

    private String listBody() throws Exception {
        return mvc.perform(get("/api/admin/businesses").header("Authorization", admin))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    @Test
    void kartYoksaCardNull() throws Exception {
        assertThat(row().get("card").isNull()).isTrue();

        checkout("PRO", "AYLIK");
        assertThat(row().get("card").isNull()).isTrue();
    }

    @Test
    void ucretsizAydaKart_scheduled() throws Exception {
        endsAt(DAY.plusDays(5), true);
        String t = checkout("PRO", "AYLIK");
        IYZICO.fill(t);
        comeBack(t);

        JsonNode card = row().get("card");
        assertThat(card.get("status").asText()).isEqualTo("SCHEDULED");
        assertThat(card.get("nextChargeOn").asText()).isEqualTo(DAY.plusDays(6).toString());
        assertThat(card.get("graceEndsOn").isNull()).isTrue();
    }

    @Test
    void suresiBitmisKart_active() throws Exception {
        endsAt(DAY.minusDays(10), false);
        String t = checkout("PRO", "AYLIK");
        IYZICO.fill(t);
        comeBack(t);

        JsonNode card = row().get("card");
        assertThat(card.get("status").asText()).isEqualTo("ACTIVE");
        assertThat(card.get("nextChargeOn").asText()).isEqualTo(DAY.plusMonths(1).toString());
    }

    @Test
    void odemeAlinamadi_pastDue_sonraStopped() throws Exception {
        endsAt(DAY.minusDays(10), false);
        String t = checkout("PRO", "AYLIK");
        IYZICO.fill(t);
        comeBack(t);

        LocalDate d = business().getSubscriptionEndsAt();
        CLOCK.set(d.atTime(3, 5));
        IYZICO.cardWorks = false;
        IYZICO.renew(card().getSubscriptionRef());
        sync.syncAll();

        JsonNode card = row().get("card");
        assertThat(card.get("status").asText()).isEqualTo("PAST_DUE");
        assertThat(card.get("nextChargeOn").isNull()).isTrue();
        assertThat(card.get("graceEndsOn").asText()).isEqualTo(d.plusDays(3).toString());

        CLOCK.set(d.plusDays(4).atTime(11, 5));
        sync.syncAll();

        card = row().get("card");
        assertThat(card.get("status").asText()).isEqualTo("STOPPED");
        assertThat(card.get("graceEndsOn").isNull()).isTrue();
    }

    @Test
    void sahipIptal_canceled_endsAtDegismez() throws Exception {
        endsAt(DAY.minusDays(10), false);
        String t = checkout("PRO", "AYLIK");
        IYZICO.fill(t);
        comeBack(t);

        LocalDate ends = business().getSubscriptionEndsAt();
        mvc.perform(delete("/api/owner/card-subscription").header("Authorization", owner))
                .andExpect(status().isNoContent());

        JsonNode card = row().get("card");
        assertThat(card.get("status").asText()).isEqualTo("CANCELED");
        assertThat(card.get("nextChargeOn").isNull()).isTrue();
        assertThat(business().getSubscriptionEndsAt()).isEqualTo(ends);
    }

    @Test
    void adminDurdurma_cardCanceled() throws Exception {
        endsAt(DAY.minusDays(10), false);
        String t = checkout("PRO", "AYLIK");
        IYZICO.fill(t);
        comeBack(t);

        JsonNode resp = read(mvc.perform(patch("/api/admin/businesses/" + businessId)
                .header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"active\":false}"))
                .andExpect(status().isOk()));

        assertThat(resp.get("card").get("status").asText()).isEqualTo("CANCELED");
    }

    @Test
    void yanitGizliAlanIceremez() throws Exception {
        endsAt(DAY.minusDays(10), false);
        String t = checkout("PRO", "AYLIK");
        IYZICO.fill(t);
        comeBack(t);

        CardSubscription c = card();
        JsonNode card = row().get("card");
        List<String> names = new ArrayList<>();
        card.fieldNames().forEachRemaining(names::add);
        assertThat(names).containsExactlyInAnyOrder("status", "nextChargeOn", "graceEndsOn");

        String body = listBody();
        assertThat(c.getSubscriptionRef()).isNotBlank();
        assertThat(body).doesNotContain(c.getSubscriptionRef());
        if (c.getCustomerRef() != null) {
            assertThat(body).doesNotContain(c.getCustomerRef());
        }
        assertThat(body).doesNotContain(c.getFormToken());
    }

    @Test
    void listeNPlus1Yok() throws Exception {
        SessionFactory sf = emf.unwrap(SessionFactory.class);
        Statistics stats = sf.getStatistics();
        stats.setStatisticsEnabled(true);
        try {
            long before = stats.getQueryExecutionCount();
            list();
            long first = stats.getQueryExecutionCount() - before;

            String email = "ikinci" + System.nanoTime() + "@test.com";
            long secondId = read(mvc.perform(post("/api/admin/businesses").header("Authorization", admin)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"businessName\":\"Ikinci Kuafor\",\"ownerFullName\":\"Veli Usta\",\"ownerEmail\":\"" + email
                            + "\",\"ownerPassword\":\"guclu-sifre-1x7\",\"ownerPhone\":\"05391112255\",\"subscriptionYears\":1}"))
                    .andExpect(status().isCreated())).get("id").asLong();

            CardSubscription c = new CardSubscription();
            c.setBusinessId(secondId);
            c.setPlan(SubscriptionPlan.PRO);
            c.setPeriod(BillingPeriod.AYLIK);
            c.setStatus(CardSubscriptionStatus.CANCELED); // açık kalırsa öbür testlerin eşitlemesine girer
            c.setFormToken("form-" + System.nanoTime());
            c.setSubscriptionRef("sub-" + System.nanoTime());
            c.setCreatedAt(LocalDateTime.now(CLOCK));
            cards.save(c);

            long before2 = stats.getQueryExecutionCount();
            list();
            long second = stats.getQueryExecutionCount() - before2;

            assertThat(second).isEqualTo(first);
        } finally {
            stats.setStatisticsEnabled(false);
        }
    }
}
