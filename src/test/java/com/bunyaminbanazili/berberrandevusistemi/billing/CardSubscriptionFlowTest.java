package com.bunyaminbanazili.berberrandevusistemi.billing;

import com.bunyaminbanazili.berberrandevusistemi.entity.BusinessPayment;
import com.bunyaminbanazili.berberrandevusistemi.entity.CardSubscription;
import com.bunyaminbanazili.berberrandevusistemi.enums.CardSubscriptionStatus;
import com.bunyaminbanazili.berberrandevusistemi.notification.SubscriptionReminderJob;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.transaction.support.TransactionTemplate;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Kart aboneliği akışı: iptal, dönüş, bildirim imzası ve diğer bağlantılar. */
class CardSubscriptionFlowTest extends CardSubscriptionTestBase {

    private static final String PRO = "PRO";
    private static final String AYLIK = "AYLIK";
    private static final String SECRET = "test-secret";
    private static final String MERCHANT = "123456";

    @Autowired SubscriptionReminderJob reminderJob;
    @Autowired TransactionTemplate tx;

    private static void waitFor(BooleanSupplier condition) {
        long deadline = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < deadline) {
            if (condition.getAsBoolean()) return;
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError("bekleme kesildi", e);
            }
        }
        if (!condition.getAsBoolean()) {
            throw new AssertionError("koşul 5 saniye içinde sağlanmadı");
        }
    }

    private String runningSubscription() throws Exception {
        endsAt(DAY.minusDays(1), false);
        String token = checkout(PRO, AYLIK);
        String sub = IYZICO.fill(token);
        assertThat(comeBack(token)).isEqualTo("tamam");
        return sub;
    }

    private String scheduledSubscription() throws Exception {
        endsAt(DAY.plusDays(5), true);
        String token = checkout(PRO, AYLIK);
        String sub = IYZICO.fill(token);
        assertThat(comeBack(token)).isEqualTo("tamam");
        return sub;
    }

    private String sign(String eventType, String subscriptionRef, String orderRef, String customerRef) throws Exception {
        String payload = MERCHANT + SECRET + eventType + subscriptionRef + orderRef + customerRef;
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
    }

    private String webhookBody(String subscriptionRef, String orderRef, String customerRef) {
        return "{\"orderReferenceCode\":\"" + orderRef + "\","
                + "\"customerReferenceCode\":\"" + customerRef + "\","
                + "\"subscriptionReferenceCode\":\"" + subscriptionRef + "\","
                + "\"iyziReferenceCode\":\"iyzi-1\","
                + "\"iyziEventType\":\"subscription.order.success\","
                + "\"iyziEventTime\":1700000000000}";
    }

    @Test
    void sahipIptalEder_odenmisSureSonunaKadarAcik() throws Exception {
        String sub = runningSubscription();
        LocalDate endsBefore = business().getSubscriptionEndsAt();

        mvc.perform(delete("/api/owner/card-subscription").header("Authorization", owner))
                .andExpect(status().isNoContent());

        waitFor(() -> "CANCELED".equals(IYZICO.status(sub))
                && card().getStatus() == CardSubscriptionStatus.CANCELED);

        assertThat(business().getSubscriptionEndsAt()).isEqualTo(endsBefore);
        assertThat(business().isOpenForBooking(DAY)).isTrue();
        JsonNode st = state();
        assertThat(st.path("status").isNull() || st.path("status").isMissingNode()).isTrue();

        mvc.perform(delete("/api/owner/card-subscription").header("Authorization", owner))
                .andExpect(status().isNotFound());
    }

    @Test
    void iptalSirasindaIyzicoKapaliysa_saatlikIsTamamlar() throws Exception {
        String sub = runningSubscription();
        IYZICO.down = true;

        mvc.perform(delete("/api/owner/card-subscription").header("Authorization", owner))
                .andExpect(status().isNoContent());

        assertThat(card().getStatus()).isNotEqualTo(CardSubscriptionStatus.CANCELED);
        assertThat(card().getCancelRequestedAt()).isNotNull();

        IYZICO.down = false;
        sync.syncAll();

        assertThat(IYZICO.status(sub)).isEqualTo("CANCELED");
        assertThat(card().getStatus()).isEqualTo(CardSubscriptionStatus.CANCELED);
    }

    @Test
    void iptalIstendiktenSonra_cekimHakkiVerilmez() throws Exception {
        scheduledSubscription();
        LocalDate today = DAY.plusDays(6);
        CLOCK.set(today.atTime(10, 5));
        Long id = card().getId();
        // Saatlik iş kaydı okuduktan sonra sahip iptal etti: hak sorgusu iptali o anda görür.
        tx.executeWithoutResult(s -> cards.requestCancel(List.of(id), LocalDateTime.now(CLOCK)));
        assertThat(tx.<Integer>execute(s -> cards.claimAttempt(id, today))).isZero();
    }

    @Test
    void iyzicoIptaliReddederse_sahibeOdemeAlinamadiDenmez_ekGunVerilmez() throws Exception {
        String sub = runningSubscription();
        LocalDate end = business().getSubscriptionEndsAt();
        CLOCK.set(end.atTime(3, 5));
        IYZICO.cardWorks = false;
        IYZICO.renew(sub);
        IYZICO.cancelRejected = true;

        mvc.perform(delete("/api/owner/card-subscription").header("Authorization", owner))
                .andExpect(status().isNoContent());
        waitFor(() -> IYZICO.count("cancel " + sub) == 1);
        sync.syncAll();
        assertThat(subscriptionNotices("Kartından ödeme alınamadı")).isZero();
        assertThat(business().getSubscriptionEndsAt()).isEqualTo(end);
        assertThat(card().getStatus()).isNotEqualTo(CardSubscriptionStatus.CANCELED);

        IYZICO.cancelRejected = false;
        sync.syncAll();
        assertThat(card().getStatus()).isEqualTo(CardSubscriptionStatus.CANCELED);
        assertThat(IYZICO.calls).noneMatch(c -> c.startsWith("retry") && IYZICO.orderRefs(sub).contains(c.substring(6)));
    }

    @Test
    void yoneticiDurdurunca_kartIptalOlur() throws Exception {
        String sub = runningSubscription();

        mvc.perform(patch("/api/admin/businesses/" + businessId).header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"active\":false}"))
                .andExpect(status().is2xxSuccessful());

        waitFor(() -> "CANCELED".equals(IYZICO.status(sub)));

        // Durdurulan işletmenin sahibi hiçbir panel ucuna giremez.
        checkoutRaw(form(PRO, AYLIK)).andExpect(status().isUnauthorized());
    }

    @Test
    void hesapSilinince_kartIptalOlur() throws Exception {
        endsAt(DAY.plusDays(5), true);
        String token = checkout(PRO, AYLIK);
        String sub = IYZICO.fill(token);
        assertThat(comeBack(token)).isEqualTo("tamam");
        assertThat(card().getStatus()).isEqualTo(CardSubscriptionStatus.SCHEDULED);

        mvc.perform(post("/api/panel/me/delete-account").header("Authorization", owner)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\":\"guclu-sifre-1x7\"}"))
                .andExpect(status().is2xxSuccessful());

        waitFor(() -> "CANCELED".equals(IYZICO.status(sub))
                && cards.findBySubscriptionRef(sub).orElseThrow().getStatus() == CardSubscriptionStatus.CANCELED);
        assertThat(cards.findBySubscriptionRef(sub).orElseThrow().getBusinessId()).isNull();
    }

    @Test
    void sayfaDonmezse_saatlikIsBulur() throws Exception {
        endsAt(DAY.plusDays(5), true);
        String token = checkout(PRO, AYLIK);
        String sub = IYZICO.fill(token);

        sync.syncAll();
        assertThat(card().getStatus()).isEqualTo(CardSubscriptionStatus.SCHEDULED);
        assertThat(card().getSubscriptionRef()).isEqualTo(sub);

        checkoutRaw(form(PRO, AYLIK)).andExpect(status().isConflict());
    }

    @Test
    void sayfaDonmedenYenidenDenerse_ikinciKartAlinmaz() throws Exception {
        endsAt(DAY.plusDays(5), true);
        String token = checkout(PRO, AYLIK);
        IYZICO.fill(token);

        checkoutRaw(form(PRO, AYLIK)).andExpect(status().isConflict());
    }

    @Test
    void ikinciAbonelikIptalEdilir() throws Exception {
        endsAt(DAY.plusDays(5), true);
        String token1 = checkout(PRO, AYLIK);
        String token2 = checkout(PRO, AYLIK);
        String sub1 = IYZICO.fill(token1);
        String sub2 = IYZICO.fill(token2);

        assertThat(comeBack(token1)).isEqualTo("tamam");
        assertThat(comeBack(token2)).isEqualTo("hata");

        waitFor(() -> "CANCELED".equals(IYZICO.status(sub2)));
        assertThat(IYZICO.status(sub1)).isNotEqualTo("CANCELED");
    }

    @Test
    void donusYabanciAdrestenGelebilir() throws Exception {
        mvc.perform(post("/api/public/iyzico/callback")
                .header("Origin", "https://sandbox-api.iyzipay.com")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("token", "yok-boyle-bir-token"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string("Location", "https://randevu.test/abonelik?sonuc=hata"));

        mvc.perform(post("/api/public/iyzico/callback")
                .header("Origin", "https://sandbox-api.iyzipay.com")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED))
                .andExpect(status().isSeeOther())
                .andExpect(header().string("Location", "https://randevu.test/abonelik?sonuc=hata"));

        mvc.perform(post("/api/public/iyzico/webhook")
                .header("Origin", "https://sandbox-api.iyzipay.com")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void bildirimImzasi() throws Exception {
        String sub = runningSubscription();
        CardSubscription row = card();
        String customerRef = row.getCustomerRef();

        CLOCK.set(business().getSubscriptionEndsAt().atTime(10, 5));
        IYZICO.renew(sub);
        List<String> orders = IYZICO.orderRefs(sub);
        String orderRef = orders.get(orders.size() - 1);
        int paymentsBefore = cardPayments().size();

        String body = webhookBody(sub, orderRef, customerRef);

        mvc.perform(post("/api/public/iyzico/webhook")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/public/iyzico/webhook")
                .header("X-IYZ-SIGNATURE-V3", "yanlis-imza")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/public/iyzico/webhook")
                .header("X-IYZ-SIGNATURE-V3", sign("subscription.order.success", sub, orderRef, customerRef))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{bozuk"))
                .andExpect(status().isForbidden());

        assertThat(cardPayments()).hasSize(paymentsBefore);

        mvc.perform(post("/api/public/iyzico/webhook")
                .header("X-IYZ-SIGNATURE-V3", sign("subscription.order.success", sub, orderRef, customerRef))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
                .andExpect(status().isOk());

        waitFor(() -> cardPayments().size() == paymentsBefore + 1);

        String unknownBody = webhookBody("yok-boyle-bir-abonelik", "ord-x", "cus-x");
        mvc.perform(post("/api/public/iyzico/webhook")
                .header("X-IYZ-SIGNATURE-V3", sign("subscription.order.success", "yok-boyle-bir-abonelik", "ord-x", "cus-x"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(unknownBody))
                .andExpect(status().isOk());
    }

    @Test
    void kartOdemesiPaneldenSilinemez() throws Exception {
        runningSubscription();
        BusinessPayment cardPayment = cardPayments().get(0);

        mvc.perform(delete("/api/admin/payments/" + cardPayment.getId()).header("Authorization", admin))
                .andExpect(status().isBadRequest());

        JsonNode added = read(mvc.perform(post("/api/admin/businesses/" + businessId + "/payments")
                .header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":100,\"paidOn\":\"2026-12-01\",\"method\":\"HAVALE\"}"))
                .andExpect(status().is2xxSuccessful()));
        long manualId = added.path("id").asLong();

        mvc.perform(delete("/api/admin/payments/" + manualId).header("Authorization", admin))
                .andExpect(status().is2xxSuccessful());
    }

    @Test
    void personelGiremez_oturumsuzGiremez() throws Exception {
        mvc.perform(get("/api/owner/card-subscription"))
                .andExpect(status().isUnauthorized());

        mvc.perform(get("/api/owner/card-subscription").header("Authorization", admin))
                .andExpect(status().isForbidden());
    }

    @Test
    void formDenetimleri() throws Exception {
        long initBefore = IYZICO.calls.stream().filter(c -> c.startsWith("init")).count();

        checkoutRaw(form(PRO, AYLIK).replace("10000000146", "123")).andExpect(status().isBadRequest());

        checkoutRaw(form(PRO, AYLIK).replace("true", "false")).andExpect(status().isBadRequest());

        checkoutRaw(form(PRO, AYLIK).replace("\"plan\":\"PRO\",", "")).andExpect(status().isBadRequest());

        long initAfter = IYZICO.calls.stream().filter(c -> c.startsWith("init")).count();
        assertThat(initAfter).isEqualTo(initBefore);
    }

    @Test
    void iyzicoFormAcamazsa_kayitOlusmaz() throws Exception {
        IYZICO.down = true;

        checkoutRaw(form(PRO, AYLIK)).andExpect(status().isBadRequest());

        assertThat(cards.findByBusinessIdOrderByIdDesc(businessId)).isEmpty();
    }

    @Test
    void ucretsizSurenKartliya_ucretCekilecegiYazilir() throws Exception {
        scheduledSubscription();
        LocalDate end = business().getSubscriptionEndsAt();
        reminderJob.remind(end.minusDays(7));
        assertThat(subscriptionNotices("Ücretsiz süren 7 gün sonra bitiyor")).isEqualTo(1);
        reminderJob.remind(end.minusDays(1));
        assertThat(subscriptionNotices("Ücretsiz süren yarın bitiyor")).isEqualTo(1);
        assertThat(logs.findAll().stream().filter(n -> businessId == n.getBusinessId())
                .allMatch(n -> n.getBody().equals("Ücret kayıtlı kartından çekilecek."))).isTrue();
    }

    @Test
    void aylikKartliya_yalnizBirGunOnceYenileniyorDenir() throws Exception {
        runningSubscription();
        LocalDate end = business().getSubscriptionEndsAt();
        reminderJob.remind(end.minusDays(7));
        assertThat(logs.findAll().stream().filter(n -> businessId == n.getBusinessId())).isEmpty();
        reminderJob.remind(end.minusDays(1));
        assertThat(subscriptionNotices("Paketin yarın yenileniyor")).isEqualTo(1);
    }

    @Test
    void oncekiFormSorulamazsa_yeniFormAcilmaz() throws Exception {
        endsAt(DAY.plusDays(5), true);
        checkout(PRO, AYLIK);
        long initBefore = IYZICO.calls.stream().filter(c -> c.startsWith("init")).count();

        IYZICO.down = true;
        checkoutRaw(form(PRO, AYLIK)).andExpect(status().isBadRequest());

        IYZICO.down = false;
        assertThat(cards.findByBusinessIdOrderByIdDesc(businessId)).hasSize(1);
        long initAfter = IYZICO.calls.stream().filter(c -> c.startsWith("init")).count();
        assertThat(initAfter).isEqualTo(initBefore);
    }

    @Test
    void odemeSonucuGecGelirse() throws Exception {
        IYZICO.resultLater = true;
        endsAt(DAY.minusDays(1), false);
        String token = checkout(PRO, AYLIK);
        String sub = IYZICO.fill(token);

        assertThat(comeBack(token)).isEqualTo("bekliyor");
        assertThat(business().isOpenForBooking(DAY)).isFalse();
        assertThat(cardPayments()).isEmpty();

        IYZICO.settle(sub, true);
        sync.syncAll();

        assertThat(card().getStatus()).isEqualTo(CardSubscriptionStatus.ACTIVE);
        assertThat(business().isOpenForBooking(DAY)).isTrue();
        assertThat(cardPayments()).hasSize(1);
    }

    @Test
    void baslatilanCekiminSonucuGecGelirse_ikinciKezBaslatilmaz() throws Exception {
        endsAt(DAY.plusDays(5), true);
        String token = checkout(PRO, AYLIK);
        String sub = IYZICO.fill(token);
        assertThat(comeBack(token)).isEqualTo("tamam");
        assertThat(card().getStatus()).isEqualTo(CardSubscriptionStatus.SCHEDULED);

        IYZICO.resultLater = true;
        CLOCK.set(DAY.plusDays(6).atTime(10, 5));
        sync.syncAll();
        assertThat(IYZICO.count("activate " + sub)).isEqualTo(1);
        assertThat(cardPayments()).isEmpty();
        assertThat(business().isOpenForBooking(DAY.plusDays(6))).isTrue();

        CLOCK.set(DAY.plusDays(7).atTime(10, 5));
        sync.syncAll();
        assertThat(IYZICO.count("activate " + sub)).isEqualTo(1);

        IYZICO.settle(sub, false);
        sync.syncAll();
        assertThat(card().getStatus()).isEqualTo(CardSubscriptionStatus.PAST_DUE);
        assertThat(cardPayments()).isEmpty();
    }

    @Test
    void baskaIsletmeninKartiGorulmez() throws Exception {
        String subA = runningSubscription();

        String email = "kartabone2" + System.nanoTime() + "@test.com";
        long otherId = read(mvc.perform(post("/api/admin/businesses").header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"businessName\":\"Diger Kuafor\",\"ownerFullName\":\"Veli Usta\",\"ownerEmail\":\"" + email
                        + "\",\"ownerPassword\":\"guclu-sifre-1x7\",\"ownerPhone\":\"05391112245\",\"subscriptionYears\":1}"))
                .andExpect(status().isCreated())).get("id").asLong();
        assertThat(otherId).isNotEqualTo(businessId);

        String otherOwner = "Bearer " + read(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"guclu-sifre-1x7\"}"))
                .andExpect(status().isOk())).get("accessToken").asText();

        JsonNode st = read(mvc.perform(get("/api/owner/card-subscription").header("Authorization", otherOwner))
                .andExpect(status().isOk()));
        assertThat(st.path("status").isNull() || st.path("status").isMissingNode()).isTrue();

        mvc.perform(delete("/api/owner/card-subscription").header("Authorization", otherOwner))
                .andExpect(status().isNotFound());

        mvc.perform(post("/api/owner/card-subscription/card").header("Authorization", otherOwner))
                .andExpect(status().isNotFound());

        assertThat(IYZICO.status(subA)).isEqualTo("ACTIVE");
    }
}
