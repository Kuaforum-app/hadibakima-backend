package com.bunyaminbanazili.berberrandevusistemi.billing;

import com.bunyaminbanazili.berberrandevusistemi.entity.BusinessPayment;
import com.bunyaminbanazili.berberrandevusistemi.entity.CardSubscription;
import com.bunyaminbanazili.berberrandevusistemi.enums.CardSubscriptionStatus;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Kart aboneliği çekim akışı: form, ilk çekim, yenileme, ek süre, iptal. */
class CardSubscriptionChargeTest extends CardSubscriptionTestBase {

    private static final String PRO = "PRO";
    private static final String BASLANGIC = "BASLANGIC";
    private static final String AYLIK = "AYLIK";
    private static final String YILLIK = "YILLIK";

    @Test
    void ucretsizAydaKartGirilir_ilkUcretSureBitinceCekilir() throws Exception {
        endsAt(DAY.plusDays(5), true);
        String token = checkout(PRO, AYLIK);

        JsonNode init = IYZICO.lastInit();
        assertThat(init.path("subscriptionInitialStatus").asText()).isEqualTo("PENDING");
        assertThat(init.path("pricingPlanReferenceCode").asText()).isEqualTo("pro-aylik");
        assertThat(init.path("customer").path("gsmNumber").asText()).isEqualTo("+905321234567");

        assertThat(comeBack(token)).isEqualTo("hata");
        assertThat(card().getStatus()).isEqualTo(CardSubscriptionStatus.FORM);

        String sub = IYZICO.fill(token);
        assertThat(comeBack(token)).isEqualTo("tamam");
        assertThat(card().getStatus()).isEqualTo(CardSubscriptionStatus.SCHEDULED);
        assertThat(state().path("nextChargeOn").asText()).isEqualTo(DAY.plusDays(6).toString());
        assertThat(cardPayments()).isEmpty();
        assertThat(business().getSubscriptionEndsAt()).isEqualTo(DAY.plusDays(5));

        CLOCK.set(DAY.plusDays(5).atTime(23, 5));
        sync.syncAll();
        assertThat(IYZICO.count("activate " + sub)).isZero();

        CLOCK.set(DAY.plusDays(6).atTime(0, 5));
        sync.syncAll();
        assertThat(IYZICO.count("activate " + sub)).isZero();
        assertThat(business().getSubscriptionEndsAt()).isEqualTo(DAY.plusDays(8));
        assertThat(business().isOpenForBooking(DAY.plusDays(6))).isTrue();

        CLOCK.set(DAY.plusDays(6).atTime(10, 5));
        sync.syncAll();
        sync.syncAll();
        assertThat(IYZICO.count("activate " + sub)).isEqualTo(1);
        assertThat(card().getStatus()).isEqualTo(CardSubscriptionStatus.ACTIVE);
        assertThat(business().getSubscriptionEndsAt()).isEqualTo(DAY.plusDays(6).plusMonths(1));
        assertThat(business().isTrial()).isFalse();

        List<BusinessPayment> pays = cardPayments();
        assertThat(pays).hasSize(1);
        BusinessPayment p = pays.get(0);
        assertThat(p.getAmount()).isEqualByComparingTo(new BigDecimal("1499"));
        assertThat(p.getMethod()).isEqualTo("KART");
        assertThat(p.getCreatedBy()).isEqualTo("iyzico");
        assertThat(p.getExternalRef()).isNotBlank();
        assertThat(p.getNote()).isEqualTo("Kart aboneliği: Pro aylık");

        CLOCK.set(DAY.plusDays(7).atTime(10, 5));
        sync.syncAll();
        assertThat(cardPayments()).hasSize(1);
    }

    @Test
    void suresiBitmisIsletme_hemenOder() throws Exception {
        endsAt(DAY.minusDays(10), false);
        String token = checkout(BASLANGIC, YILLIK);

        JsonNode init = IYZICO.lastInit();
        assertThat(init.path("subscriptionInitialStatus").asText()).isEqualTo("ACTIVE");
        assertThat(init.path("pricingPlanReferenceCode").asText()).isEqualTo("baslangic-yillik");

        IYZICO.fill(token);
        assertThat(comeBack(token)).isEqualTo("tamam");
        assertThat(business().getSubscriptionEndsAt()).isEqualTo(DAY.plusYears(1));
        assertThat(business().getPlan().name()).isEqualTo(BASLANGIC);

        List<BusinessPayment> pays = cardPayments();
        assertThat(pays).hasSize(1);
        assertThat(pays.get(0).getAmount()).isEqualByComparingTo(new BigDecimal("9990"));
    }

    @Test
    void yenilemeCekilemez_ucGunAcik_gundeBirDenenir() throws Exception {
        endsAt(DAY.minusDays(10), false);
        String token = checkout(PRO, AYLIK);
        IYZICO.fill(token);
        assertThat(comeBack(token)).isEqualTo("tamam");
        LocalDate d = business().getSubscriptionEndsAt();
        String sub = card().getSubscriptionRef();

        CLOCK.set(d.atTime(3, 5));
        IYZICO.cardWorks = false;
        IYZICO.renew(sub);
        sync.syncAll();
        assertThat(card().getStatus()).isEqualTo(CardSubscriptionStatus.PAST_DUE);
        assertThat(business().getSubscriptionEndsAt()).isEqualTo(d.plusDays(3));
        assertThat(subscriptionNotices("Kartından ödeme alınamadı")).isEqualTo(1);
        assertThat(state().path("graceEndsOn").asText()).isEqualTo(d.plusDays(3).toString());

        CLOCK.set(d.atTime(11, 5));
        sync.syncAll();
        assertThat(IYZICO.count("retry " + lastOrder(sub))).isZero();

        CLOCK.set(d.plusDays(1).atTime(9, 5));
        sync.syncAll();
        assertThat(IYZICO.count("retry " + lastOrder(sub))).isZero();

        CLOCK.set(d.plusDays(1).atTime(10, 5));
        sync.syncAll();
        CLOCK.set(d.plusDays(1).atTime(11, 5));
        sync.syncAll();
        assertThat(IYZICO.count("retry " + lastOrder(sub))).isEqualTo(1);
        assertThat(subscriptionNotices("Kartından ödeme alınamadı")).isEqualTo(1);

        CLOCK.set(d.plusDays(2).atTime(10, 5));
        IYZICO.cardWorks = true;
        sync.syncAll();
        assertThat(card().getStatus()).isEqualTo(CardSubscriptionStatus.ACTIVE);
        assertThat(business().getSubscriptionEndsAt()).isEqualTo(d.plusMonths(1));
        assertThat(card().getPastDueSince()).isNull();
        assertThat(cardPayments()).hasSize(2);
    }

    @Test
    void ucGundeOdenmezse_iptalOlur_yeniKartHemenCekilir() throws Exception {
        endsAt(DAY.minusDays(10), false);
        String token = checkout(PRO, AYLIK);
        IYZICO.fill(token);
        assertThat(comeBack(token)).isEqualTo("tamam");
        LocalDate d = business().getSubscriptionEndsAt();
        String sub = card().getSubscriptionRef();

        CLOCK.set(d.atTime(3, 5));
        IYZICO.cardWorks = false;
        IYZICO.renew(sub);
        sync.syncAll();
        assertThat(card().getStatus()).isEqualTo(CardSubscriptionStatus.PAST_DUE);

        for (int i = 1; i <= 3; i++) {
            CLOCK.set(d.plusDays(i).atTime(10, 5));
            sync.syncAll();
        }
        CLOCK.set(d.plusDays(4).atTime(0, 5));
        sync.syncAll();

        assertThat(IYZICO.status(sub)).isEqualTo("CANCELED");
        assertThat(card().getStatus()).isEqualTo(CardSubscriptionStatus.CANCELED);
        assertThat(business().getSubscriptionEndsAt()).isEqualTo(d.plusDays(3));
        assertThat(business().isOpenForBooking(d.plusDays(4))).isFalse();
        JsonNode st = state();
        assertThat(st.path("status").isNull() || st.path("status").isMissingNode()).isTrue();
        assertThat(st.path("chargesNow").asBoolean()).isTrue();
    }

    @Test
    void ekSuredeIptalEdipYeniKartGiren_ekGunKazanamaz() throws Exception {
        endsAt(DAY.minusDays(10), false);
        String token = checkout(PRO, AYLIK);
        IYZICO.fill(token);
        assertThat(comeBack(token)).isEqualTo("tamam");
        LocalDate d = business().getSubscriptionEndsAt();
        String sub = card().getSubscriptionRef();

        CLOCK.set(d.atTime(3, 5));
        IYZICO.cardWorks = false;
        IYZICO.renew(sub);
        sync.syncAll();
        assertThat(card().getStatus()).isEqualTo(CardSubscriptionStatus.PAST_DUE);

        mvc.perform(delete("/api/owner/card-subscription").header("Authorization", owner))
                .andExpect(status().isNoContent());
        waitCanceled(sub);

        String token2 = checkout(PRO, AYLIK);
        assertThat(IYZICO.lastInit().path("subscriptionInitialStatus").asText()).isEqualTo("ACTIVE");
    }

    @Test
    void kartDegisince_ayniGunYenidenDenenir() throws Exception {
        endsAt(DAY.minusDays(10), false);
        String token = checkout(PRO, AYLIK);
        IYZICO.fill(token);
        assertThat(comeBack(token)).isEqualTo("tamam");
        LocalDate d = business().getSubscriptionEndsAt();
        String sub = card().getSubscriptionRef();

        CLOCK.set(d.atTime(3, 5));
        IYZICO.cardWorks = false;
        IYZICO.renew(sub);
        sync.syncAll();
        assertThat(card().getStatus()).isEqualTo(CardSubscriptionStatus.PAST_DUE);

        JsonNode resp = read(mvc.perform(post("/api/owner/card-subscription/card")
                .header("Authorization", owner)).andExpect(status().isOk()));
        assertThat(resp.path("chargesNow").asBoolean()).isTrue();
        String cardToken = resp.path("token").asText();

        IYZICO.cardWorks = true;
        assertThat(comeBack(cardToken)).isEqualTo("tamam");
        assertThat(card().getStatus()).isEqualTo(CardSubscriptionStatus.ACTIVE);
        assertThat(IYZICO.count("retry " + lastOrder(sub))).isEqualTo(1);
    }

    @Test
    void baslatmaIstegiBelirsizse_ikinciKezCekilmez() throws Exception {
        endsAt(DAY.plusDays(5), true);
        String token = checkout(PRO, AYLIK);
        String sub = IYZICO.fill(token);
        assertThat(comeBack(token)).isEqualTo("tamam");
        assertThat(card().getStatus()).isEqualTo(CardSubscriptionStatus.SCHEDULED);

        CLOCK.set(DAY.plusDays(6).atTime(10, 5));
        IYZICO.activateFailsAfterCharge = true;
        sync.syncAll();
        assertThat(IYZICO.count("activate " + sub)).isEqualTo(1);
        assertThat(cardPayments()).isEmpty();

        IYZICO.activateFailsAfterCharge = false;
        CLOCK.set(DAY.plusDays(6).atTime(11, 5));
        sync.syncAll();
        assertThat(IYZICO.count("activate " + sub)).isEqualTo(1);
        assertThat(card().getStatus()).isEqualTo(CardSubscriptionStatus.ACTIVE);
        assertThat(cardPayments()).hasSize(1);
    }

    @Test
    void cekimdenOnceIptalEdipYeniKartGiren_ekGunKazanamaz() throws Exception {
        endsAt(DAY.plusDays(5), true);
        String token = checkout(PRO, AYLIK);
        String sub = IYZICO.fill(token);
        assertThat(comeBack(token)).isEqualTo("tamam");
        assertThat(card().getStatus()).isEqualTo(CardSubscriptionStatus.SCHEDULED);

        CLOCK.set(DAY.plusDays(6).atTime(0, 5));
        sync.syncAll();
        assertThat(business().getSubscriptionEndsAt()).isEqualTo(DAY.plusDays(8));

        mvc.perform(delete("/api/owner/card-subscription").header("Authorization", owner))
                .andExpect(status().isNoContent());
        waitCanceled(sub);

        JsonNode st = state();
        assertThat(st.path("status").isNull() || st.path("status").isMissingNode()).isTrue();
        assertThat(st.path("chargesNow").asBoolean()).isTrue();

        checkout(PRO, AYLIK);
        assertThat(IYZICO.lastInit().path("subscriptionInitialStatus").asText()).isEqualTo("ACTIVE");
    }

    @Test
    void suresiElleUzatilmisIsletmeden_erkenCekilmez() throws Exception {
        endsAt(DAY.minusDays(10), false);
        String token = checkout(PRO, AYLIK);
        IYZICO.fill(token);
        assertThat(comeBack(token)).isEqualTo("tamam");
        LocalDate d = business().getSubscriptionEndsAt();
        String sub = card().getSubscriptionRef();

        CLOCK.set(d.atTime(3, 5));
        IYZICO.cardWorks = false;
        IYZICO.renew(sub);
        sync.syncAll();
        assertThat(card().getStatus()).isEqualTo(CardSubscriptionStatus.PAST_DUE);

        mvc.perform(delete("/api/owner/card-subscription").header("Authorization", owner))
                .andExpect(status().isNoContent());
        waitCanceled(sub);

        endsAt(DAY.plusYears(1), false);
        assertThat(state().path("chargesNow").asBoolean()).isFalse();

        checkout(PRO, AYLIK);
        assertThat(IYZICO.lastInit().path("subscriptionInitialStatus").asText()).isEqualTo("PENDING");
    }

    private String lastOrder(String sub) {
        List<String> refs = IYZICO.orderRefs(sub);
        return refs.get(refs.size() - 1);
    }

    private void waitCanceled(String sub) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < deadline) {
            if ("CANCELED".equals(IYZICO.status(sub))) return;
            Thread.sleep(50);
        }
        assertThat(IYZICO.status(sub)).isEqualTo("CANCELED");
    }
}
