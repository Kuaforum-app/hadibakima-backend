package com.bunyaminbanazili.berberrandevusistemi.billing;

import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.notification.PushMessage;
import com.bunyaminbanazili.berberrandevusistemi.notification.SubscriptionReminderJob;
import com.bunyaminbanazili.berberrandevusistemi.repository.StaffRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@RecordApplicationEvents
class AutoRenewTest extends CardSubscriptionTestBase {

    @Autowired ApplicationEvents events;
    @Autowired SubscriptionReminderJob job;
    @Autowired StaffRepository staffs;
    @Autowired PlatformTransactionManager txManager;

    private String ownerEmail() {
        TransactionTemplate tx = new TransactionTemplate(txManager);
        return tx.execute(status -> staffs.findAll().stream()
                .filter(s -> s.getBusiness() != null && s.getBusiness().getId() == businessId && s.isOwner())
                .map(Staff::getEmail)
                .findFirst()
                .orElseThrow());
    }

    private JsonNode login(String email, String password) throws Exception {
        return read(mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk()));
    }

    private boolean autoRenew(String email, String password) throws Exception {
        JsonNode r = login(email, password);
        assertThat(r.has("autoRenew")).isTrue();
        return r.get("autoRenew").asBoolean();
    }

    private boolean autoRenew() throws Exception {
        return autoRenew(ownerEmail(), "guclu-sifre-1x7");
    }

    private void activeCard() throws Exception {
        endsAt(DAY.minusDays(10), false);
        String t = checkout("PRO", "AYLIK");
        IYZICO.fill(t);
        comeBack(t);
    }

    private void scheduledCard() throws Exception {
        endsAt(DAY.plusDays(5), true);
        String t = checkout("PRO", "AYLIK");
        IYZICO.fill(t);
        comeBack(t);
    }

    private String device(String platform) throws Exception {
        String token = "ExponentPushToken[" + System.nanoTime() + "]";
        String installationId = "inst-" + System.nanoTime();
        String body = platform == null
                ? "{\"token\":\"" + token + "\",\"installationId\":\"" + installationId + "\"}"
                : "{\"token\":\"" + token + "\",\"platform\":\"" + platform + "\",\"installationId\":\"" + installationId + "\"}";
        mvc.perform(post("/api/panel/devices")
                        .header("Authorization", owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().is2xxSuccessful());
        return token;
    }

    private long subscriptionNoticesContaining(String part) {
        return logs.findAll().stream()
                .filter(n -> businessId == n.getBusinessId()
                        && "SUBSCRIPTION".equals(n.getType())
                        && n.getTitle() != null
                        && n.getTitle().contains(part))
                .count();
    }

    @Test
    void kartYoksaVeFormDoldurulmadiysa_false() throws Exception {
        assertThat(autoRenew()).isFalse();

        checkout("PRO", "AYLIK");
        assertThat(autoRenew()).isFalse();
    }

    @Test
    void ucretsizAydaKart_true() throws Exception {
        scheduledCard();
        assertThat(autoRenew()).isTrue();

        JsonNode login = login(ownerEmail(), "guclu-sifre-1x7");
        assertThat(login.has("autoRenew")).isTrue();
        assertThat(login.get("autoRenew").asBoolean()).isTrue();

        String refreshToken = login.get("refreshToken").asText();
        JsonNode refreshed = read(mvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + refreshToken + "\"}"))
                .andExpect(status().isOk()));
        assertThat(refreshed.has("autoRenew")).isTrue();
        assertThat(refreshed.get("autoRenew").asBoolean()).isTrue();
    }

    @Test
    void odemesiAlinmisKart_true() throws Exception {
        activeCard();
        assertThat(autoRenew()).isTrue();
    }

    @Test
    void odemeAlinamadi_false() throws Exception {
        activeCard();

        LocalDate d = business().getSubscriptionEndsAt();
        CLOCK.set(d.atTime(3, 5));
        IYZICO.cardWorks = false;
        IYZICO.renew(card().getSubscriptionRef());
        sync.syncAll();

        assertThat(card().getStatus().name()).isEqualTo("PAST_DUE");
        assertThat(autoRenew()).isFalse();

        CLOCK.set(d.plusDays(4).atTime(11, 5));
        sync.syncAll();

        assertThat(card().getStatus().name()).isEqualTo("CANCELED");
        assertThat(autoRenew()).isFalse();
    }

    @Test
    void sahipIptal_false() throws Exception {
        activeCard();

        mvc.perform(delete("/api/owner/card-subscription").header("Authorization", owner))
                .andExpect(status().isNoContent());

        assertThat(autoRenew()).isFalse();
    }

    @Test
    void yoneticide_false() throws Exception {
        assertThat(autoRenew("admin@test.com", "admin12345")).isFalse();
    }

    @Test
    void bitiyorBildirimi_iPhonaGitmez_androideGider() throws Exception {
        String ios = device("ios");
        String android = device("android");
        String platformsuz = device(null);

        endsAt(DAY.plusDays(1), false);
        job.remind(DAY);

        List<PushMessage> msgs = events.stream(PushMessage.class)
                .filter(m -> "Paketin yarın bitiyor".equals(m.title()))
                .filter(m -> m.tokens().contains(ios)
                        || m.tokens().contains(android)
                        || m.tokens().contains(platformsuz))
                .toList();

        assertThat(msgs).hasSize(1);
        PushMessage msg = msgs.get(0);
        assertThat(msg.tokens()).contains(android, platformsuz).doesNotContain(ios);
        assertThat(subscriptionNotices("Paketin yarın bitiyor")).isEqualTo(1);
    }

    @Test
    void yalnizIphone_pushYok() throws Exception {
        String ios = device("ios");

        endsAt(DAY.plusDays(1), false);
        job.remind(DAY);

        assertThat(events.stream(PushMessage.class).noneMatch(m -> m.tokens().contains(ios))).isTrue();
    }

    @Test
    void karti_yenilenecek_isletmeye_bitiyor_gitmez() throws Exception {
        activeCard();
        String ios = device("ios");

        LocalDate end = business().getSubscriptionEndsAt();
        job.remind(end.minusDays(7));
        job.remind(end.minusDays(1));

        assertThat(subscriptionNoticesContaining("bitiyor")).isZero();
        assertThat(subscriptionNotices("Paketin yarın yenileniyor")).isEqualTo(1);
        assertThat(events.stream(PushMessage.class)
                .noneMatch(m -> "Paketin yarın yenileniyor".equals(m.title()) && m.tokens().contains(ios)))
                .isTrue();
    }
}
