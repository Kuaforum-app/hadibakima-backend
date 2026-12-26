package com.bunyaminbanazili.berberrandevusistemi.billing;

import com.bunyaminbanazili.berberrandevusistemi.account.MailMessage;
import com.bunyaminbanazili.berberrandevusistemi.entity.CardSubscription;
import com.bunyaminbanazili.berberrandevusistemi.entity.CustomerMessage;
import com.bunyaminbanazili.berberrandevusistemi.entity.WhatsAppOptOut;
import com.bunyaminbanazili.berberrandevusistemi.enums.CardSubscriptionStatus;
import com.bunyaminbanazili.berberrandevusistemi.notification.PushMessage;
import com.bunyaminbanazili.berberrandevusistemi.notification.SubscriptionReminderJob;
import com.bunyaminbanazili.berberrandevusistemi.notification.whatsapp.WhatsAppGateway;
import com.bunyaminbanazili.berberrandevusistemi.notification.whatsapp.WhatsAppTemplate;
import com.bunyaminbanazili.berberrandevusistemi.notification.whatsapp.WhatsAppWebhookService;
import com.bunyaminbanazili.berberrandevusistemi.repository.CustomerMessageRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.StaffRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.WhatsAppOptOutRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@RecordApplicationEvents
@TestPropertySource(properties = {
        "app.whatsapp.enabled=true",
        "app.whatsapp.token=test-token",
        "app.whatsapp.phone-number-id=123",
        "app.whatsapp.app-secret=test-secret",
        "app.whatsapp.verify-token=dogrula-123"
})
@Import(RenewalNoticeTest.FakeConfig.class)
class RenewalNoticeTest extends CardSubscriptionTestBase {

    @Autowired ApplicationEvents events;
    @Autowired SubscriptionReminderJob job;
    @Autowired RenewalNotice notice;
    @Autowired CustomerMessageRepository messages;
    @Autowired WhatsAppOptOutRepository optOuts;
    @Autowired StaffRepository staffs;
    @Autowired PlatformTransactionManager txManager;
    @Autowired WhatsAppWebhookService webhook;
    @Autowired FakeGateway gateway;

    @TestConfiguration
    static class FakeConfig {
        @Bean
        @Primary
        FakeGateway fakeGateway() {
            return new FakeGateway();
        }
    }

    static class FakeGateway implements WhatsAppGateway {
        final CopyOnWriteArrayList<WhatsAppTemplate> sent = new CopyOnWriteArrayList<>();
        volatile boolean fail;
        volatile boolean boom;

        @Override
        public Optional<String> send(WhatsAppTemplate t) {
            if (boom) throw new RuntimeException("boom");
            if (fail) return Optional.empty();
            sent.add(t);
            return Optional.of("wamid." + System.nanoTime());
        }
    }

    @BeforeEach
    void reset() {
        gateway.fail = false;
        gateway.boom = false;
        gateway.sent.clear();
        messages.deleteAll();
        optOuts.deleteAll();
        onlyThisBusiness();
    }

    private void activeCard(String plan, String period) throws Exception {
        endsAt(DAY.minusDays(10), false);
        String t = checkout(plan, period);
        IYZICO.fill(t);
        comeBack(t);
    }

    private void scheduledCard(boolean trial) throws Exception {
        endsAt(DAY.plusDays(10), trial);
        String t = checkout("PRO", "AYLIK");
        IYZICO.fill(t);
        comeBack(t);
    }

    private void runOn(LocalDate day) {
        CLOCK.set(day.atTime(10, 5));
        job.remind(day);
        notice.run();
    }

    private List<CustomerMessage> row() {
        return messages.findAll().stream()
                .filter(m -> m.getBusinessId() == businessId)
                .filter(m -> m.getType() != null && m.getType().startsWith("RENEWAL_"))
                .toList();
    }

    private List<MailMessage> mails() {
        return events.stream(MailMessage.class)
                .filter(m -> m.subject() != null
                        && (m.subject().contains("yenileniyor") || m.subject().contains("bitiyor")))
                .toList();
    }

    private String device(String platform) throws Exception {
        String token = "ExponentPushToken[" + System.nanoTime() + "]";
        String installationId = "inst-" + System.nanoTime();
        String body = "{\"token\":\"" + token + "\",\"platform\":\"" + platform
                + "\",\"installationId\":\"" + installationId + "\"}";
        mvc.perform(post("/api/panel/devices")
                        .header("Authorization", owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().is2xxSuccessful());
        return token;
    }

    @Test
    void hatAcik_sablonGider() throws Exception {
        activeCard("PRO", "AYLIK");
        LocalDate end = business().getSubscriptionEndsAt();
        runOn(end.minusDays(1));

        assertThat(gateway.sent).hasSize(1);
        WhatsAppTemplate t = gateway.sent.get(0);
        assertThat(t.to()).isEqualTo("5391112244");
        assertThat(t.name()).isEqualTo("abonelik_yenileme");
        assertThat(t.bodyParams()).containsExactly("Ali", "yarın", "Kart Abone Kuafor", "Pro, aylık", "1.499 ₺");
        assertThat(t.quickReplyPayloads()).isEmpty();
        assertThat(t.urlButtonParam()).isNull();
        assertThat(mails()).isEmpty();
        assertThat(row()).hasSize(1);
        CustomerMessage m = row().get(0);
        assertThat(m.getStatus()).isEqualTo("SENT");
        assertThat(m.getWaMessageId()).isNotBlank();
        assertThat(m.getAppointmentId()).isNull();
    }

    @Test
    void baslangicPaketi_deAlir() throws Exception {
        activeCard("BASLANGIC", "AYLIK");
        LocalDate end = business().getSubscriptionEndsAt();
        runOn(end.minusDays(1));

        assertThat(gateway.sent).hasSize(1);
        assertThat(gateway.sent.get(0).bodyParams())
                .containsExactly("Ali", "yarın", "Kart Abone Kuafor", "Başlangıç, aylık", "999 ₺");
    }

    @Test
    void yillik_yediGunVeBirGun() throws Exception {
        activeCard("PRO", "YILLIK");
        LocalDate end = business().getSubscriptionEndsAt();
        runOn(end.minusDays(7));
        runOn(end.minusDays(1));

        assertThat(gateway.sent).hasSize(2);
        assertThat(gateway.sent.get(0).bodyParams())
                .containsExactly("Ali", "7 gün sonra", "Kart Abone Kuafor", "Pro, yıllık", "14.990 ₺");
        assertThat(gateway.sent.get(1).bodyParams())
                .containsExactly("Ali", "yarın", "Kart Abone Kuafor", "Pro, yıllık", "14.990 ₺");
    }

    @Test
    void ikinciCalistirma_tekrarGitmez() throws Exception {
        activeCard("PRO", "AYLIK");
        LocalDate end = business().getSubscriptionEndsAt();
        LocalDate day = end.minusDays(1);
        runOn(day);
        runOn(day);
        CLOCK.set(day.atTime(10, 5));
        notice.run();

        assertThat(gateway.sent).hasSize(1);
        assertThat(mails()).isEmpty();
        assertThat(subscriptionNotices("Paketin yarın yenileniyor")).isEqualTo(1);
    }

    @Test
    void gonderimHatasi_epostaGider() throws Exception {
        gateway.fail = true;
        assertMailAfterFailure();
    }

    @Test
    void gonderimHatasiBoom_epostaGider() throws Exception {
        gateway.boom = true;
        assertMailAfterFailure();
    }

    private void assertMailAfterFailure() throws Exception {
        activeCard("PRO", "AYLIK");
        LocalDate end = business().getSubscriptionEndsAt();
        LocalDate day = end.minusDays(1);
        runOn(day);

        assertThat(mails()).hasSize(1);
        MailMessage mail = mails().get(0);
        assertThat(mail.subject()).isEqualTo("Aboneliğiniz yarın yenileniyor");
        assertThat(mail.body()).contains(
                "Merhaba Ali,",
                "İşletme: Kart Abone Kuafor",
                "Paket: Pro, aylık",
                "Tutar: 1.499 ₺",
                "Ücret kayıtlı kartınızdan çekilecek.");
        assertThat(row()).hasSize(1);
        assertThat(row().get(0).getStatus()).isEqualTo("MAILED");

        CLOCK.set(day.atTime(10, 5));
        notice.run();
        assertThat(mails()).hasSize(1);
    }

    @Test
    void metaSonradanTeslimEdemezse_epostaGider() throws Exception {
        activeCard("PRO", "AYLIK");
        LocalDate end = business().getSubscriptionEndsAt();
        LocalDate day = end.minusDays(1);
        runOn(day);

        assertThat(gateway.sent).hasSize(1);
        String waId = row().get(0).getWaMessageId();
        assertThat(waId).isNotBlank();

        JsonNode payload = json.readTree("{\"entry\":[{\"changes\":[{\"value\":{\"statuses\":[{\"id\":\""
                + waId + "\",\"status\":\"failed\",\"errors\":[{\"title\":\"x\"}]}]}}]}]}");
        webhook.handle(payload);

        CLOCK.set(day.atTime(10, 5));
        notice.run();

        assertThat(mails()).hasSize(1);
        assertThat(gateway.sent).hasSize(1);
    }

    @Test
    void telefonsuzSahip_eposta() throws Exception {
        activeCard("PRO", "AYLIK");
        TransactionTemplate tx = new TransactionTemplate(txManager);
        tx.execute(status -> {
            staffs.findAll().stream()
                    .filter(s -> s.getBusiness() != null && s.getBusiness().getId() == businessId && s.isOwner())
                    .findFirst()
                    .ifPresent(s -> {
                        s.setPhoneNumber(null);
                        staffs.save(s);
                    });
            return null;
        });

        LocalDate end = business().getSubscriptionEndsAt();
        runOn(end.minusDays(1));

        assertThat(gateway.sent).isEmpty();
        assertThat(mails()).hasSize(1);
    }

    @Test
    void istemiyorumDiyen_eposta() throws Exception {
        activeCard("PRO", "AYLIK");
        optOuts.save(new WhatsAppOptOut("5391112244", LocalDateTime.now(CLOCK)));

        LocalDate end = business().getSubscriptionEndsAt();
        runOn(end.minusDays(1));

        assertThat(gateway.sent).isEmpty();
        assertThat(mails()).hasSize(1);
    }

    @Test
    void ucretsizAy_ilkCekimSablonu() throws Exception {
        scheduledCard(true);
        LocalDate end = business().getSubscriptionEndsAt();
        LocalDate day = end.minusDays(1);
        runOn(day);

        assertThat(gateway.sent).hasSize(1);
        WhatsAppTemplate t = gateway.sent.get(0);
        assertThat(t.name()).isEqualTo("abonelik_ilk_cekim");
        String date = end.plusDays(1).format(DateTimeFormatter.ofPattern("d MMMM", Locale.forLanguageTag("tr-TR")));
        assertThat(t.bodyParams()).containsExactly("Ali", "yarın", "Kart Abone Kuafor", "Pro, aylık", "1.499 ₺", date);
        assertThat(t.quickReplyPayloads()).isEmpty();
        assertThat(t.urlButtonParam()).isNull();
        assertThat(mails()).isEmpty();
        assertThat(row()).hasSize(1);
        assertThat(row().get(0).getStatus()).isEqualTo("SENT");

        CLOCK.set(day.atTime(10, 5));
        notice.run();
        assertThat(gateway.sent).hasSize(1);
    }

    @Test
    void ucretsizAy_whatsappGitmezse_eposta() throws Exception {
        gateway.fail = true;
        scheduledCard(true);
        LocalDate end = business().getSubscriptionEndsAt();
        runOn(end.minusDays(1));

        assertThat(gateway.sent).isEmpty();
        assertThat(mails()).hasSize(1);
        MailMessage mail = mails().get(0);
        assertThat(mail.subject()).isEqualTo("Ücretsiz süreniz yarın bitiyor");
        assertThat(mail.body()).doesNotContain("yenileniyor");
        String date = end.plusDays(1).format(DateTimeFormatter.ofPattern("d MMMM", Locale.forLanguageTag("tr-TR")));
        assertThat(mail.body()).contains("İlk ücret " + date + " tarihinde", "1.499 ₺");
        assertThat(row()).hasSize(1);
        assertThat(row().get(0).getStatus()).isEqualTo("MAILED");
    }

    @Test
    void ucretsizAyDegilse_abonelikSuresiBitiyor() throws Exception {
        scheduledCard(false);
        LocalDate end = business().getSubscriptionEndsAt();
        runOn(end.minusDays(1));

        assertThat(gateway.sent).isEmpty();
        assertThat(mails()).hasSize(1);
        assertThat(mails().get(0).subject()).isEqualTo("Abonelik süreniz yarın bitiyor");
    }

    @Test
    void odemesiAlinamayan_gitmez() throws Exception {
        activeCard("PRO", "AYLIK");
        LocalDate end = business().getSubscriptionEndsAt();
        LocalDate day = end.minusDays(1);
        CLOCK.set(day.atTime(10, 5));
        job.remind(day);

        CardSubscription c = card();
        c.setStatus(CardSubscriptionStatus.PAST_DUE);
        cards.save(c);

        notice.run();

        assertThat(gateway.sent).isEmpty();
        assertThat(mails()).isEmpty();
        assertThat(row()).hasSize(1);
        assertThat(row().get(0).getStatus()).isEqualTo("SKIPPED");
    }

    @Test
    void iptalEdilen_gitmez() throws Exception {
        activeCard("PRO", "AYLIK");
        mvc.perform(delete("/api/owner/card-subscription").header("Authorization", owner))
                .andExpect(status().isNoContent());

        LocalDate end = business().getSubscriptionEndsAt();
        runOn(end.minusDays(1));

        assertThat(gateway.sent).isEmpty();
        assertThat(mails()).isEmpty();
    }

    @Test
    void tutarOkunamazsa_gitmez_sonraGider() throws Exception {
        activeCard("PRO", "AYLIK");
        LocalDate end = business().getSubscriptionEndsAt();
        LocalDate day = end.minusDays(1);

        IYZICO.down = true;
        runOn(day);

        assertThat(gateway.sent).isEmpty();
        assertThat(mails()).isEmpty();
        assertThat(row()).hasSize(1);
        assertThat(row().get(0).getStatus()).isEqualTo("PENDING");

        IYZICO.down = false;
        CLOCK.set(day.atTime(10, 5));
        notice.run();

        assertThat(gateway.sent).hasSize(1);
    }

    @Test
    void birininHatasiOtekiniDurdurmaz() throws Exception {
        activeCard("PRO", "AYLIK");
        CardSubscription firstCard = card();
        firstCard.setSubscriptionRef("yok-" + System.nanoTime());
        cards.save(firstCard);
        long firstBusinessId = businessId;

        baseSetup();
        activeCard("PRO", "AYLIK");

        LocalDate end = business().getSubscriptionEndsAt();
        runOn(end.minusDays(1));

        assertThat(gateway.sent).hasSize(1);
        List<CustomerMessage> firstRows = messages.findAll().stream()
                .filter(m -> m.getBusinessId() == firstBusinessId)
                .filter(m -> m.getType() != null && m.getType().startsWith("RENEWAL_"))
                .toList();
        assertThat(firstRows).hasSize(1);
        assertThat(firstRows.get(0).getStatus()).isEqualTo("PENDING");
    }

    @Test
    void iphonaPushGitmez_androideGider() throws Exception {
        activeCard("PRO", "AYLIK");
        String ios = device("ios");
        String android = device("android");

        LocalDate end = business().getSubscriptionEndsAt();
        runOn(end.minusDays(1));

        List<PushMessage> msgs = events.stream(PushMessage.class)
                .filter(m -> "Paketin yarın yenileniyor".equals(m.title()))
                .toList();
        assertThat(msgs).hasSize(1);
        assertThat(msgs.get(0).tokens()).contains(android).doesNotContain(ios);
    }
}
