package com.bunyaminbanazili.berberrandevusistemi;

import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.CustomerMessage;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.entity.WhatsAppOptOut;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentSource;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus;
import com.bunyaminbanazili.berberrandevusistemi.notification.whatsapp.CustomerMessageJobs;
import com.bunyaminbanazili.berberrandevusistemi.notification.whatsapp.ReplyPayload;
import com.bunyaminbanazili.berberrandevusistemi.notification.whatsapp.WhatsAppGateway;
import com.bunyaminbanazili.berberrandevusistemi.notification.whatsapp.WhatsAppTemplate;
import com.bunyaminbanazili.berberrandevusistemi.repository.AppointmentRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.CustomerMessageRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.StaffRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.WhatsAppOptOutRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** WhatsApp ayarları (işletme kapatma, randevu opt-out, numara bazlı opt-out, cevap kaydı) testleri. */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "app.email-verification-required=false",
        "app.whatsapp.enabled=true",
        "app.whatsapp.token=test-token",
        "app.whatsapp.phone-number-id=123",
        "app.whatsapp.app-secret=test-secret",
        "app.whatsapp.verify-token=dogrula-123"
})
@Import(WhatsAppSettingsTest.FakeConfig.class)
class WhatsAppSettingsTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired CustomerMessageRepository messages;
    @Autowired AppointmentRepository appointments;
    @Autowired BusinessRepository businesses;
    @Autowired StaffRepository staffRepository;
    @Autowired WhatsAppOptOutRepository optOuts;
    @Autowired CustomerMessageJobs jobs;
    @Autowired FakeGateway gateway;

    Business business;
    Staff staff;
    String owner;

    @BeforeEach
    void setup() throws Exception {
        String admin = "Bearer " + read(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"admin@test.com\",\"password\":\"admin12345\"}"))
                .andExpect(status().isOk())).get("accessToken").asText();
        String email = "wstest" + System.nanoTime() + "@test.com";
        long businessId = read(mvc.perform(post("/api/admin/businesses").header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"businessName\":\"WS Ayar Test\",\"ownerFullName\":\"Ali Usta\",\"ownerEmail\":\"" + email
                        + "\",\"ownerPassword\":\"guclu-sifre-1x7\",\"ownerPhone\":\"05391112246\",\"subscriptionYears\":1}"))
                .andExpect(status().isCreated())).get("id").asLong();
        business = businesses.findById(businessId).orElseThrow();
        staff = staffRepository.findByBusinessIdOrderBySortOrderAscIdAsc(businessId).get(0);

        owner = "Bearer " + read(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"guclu-sifre-1x7\"}"))
                .andExpect(status().isOk())).get("accessToken").asText();
    }

    /** HMAC-SHA256 imzası üretir: "sha256=" + hex. */
    private String imza(byte[] body) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec("test-secret".getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String hex = java.util.HexFormat.of().formatHex(mac.doFinal(body == null ? new byte[0] : body));
        return "sha256=" + hex;
    }

    /** Webhook POST isteği gönderir (imza header ile). */
    private ResultActions webhook(String jsonGovde) throws Exception {
        byte[] bytes = jsonGovde.getBytes(StandardCharsets.UTF_8);
        return mvc.perform(post("/api/public/whatsapp/webhook")
                .contentType(MediaType.APPLICATION_JSON)
                .content(bytes)
                .header("X-Hub-Signature-256", imza(bytes)));
    }

    /** Düğme cevabı JSON gövdesi üretir (ObjectMapper ile). */
    private String dugme(String from, String payload) throws Exception {
        ObjectNode root = json.createObjectNode();
        root.put("object", "whatsapp_business_account");
        ObjectNode entry = root.putArray("entry").addObject();
        ObjectNode change = entry.putArray("changes").addObject();
        ObjectNode value = change.putObject("value");
        ObjectNode message = value.putArray("messages").addObject();
        message.put("from", from);
        message.put("id", "wamid.in1");
        message.put("type", "button");
        ObjectNode button = message.putObject("button");
        button.put("payload", payload);
        button.put("text", "x");
        return json.writeValueAsString(root);
    }

    /** Metin mesajı JSON gövdesi üretir (ObjectNode ile, zincirleme değil). */
    private String metin(String from, String body) throws Exception {
        ObjectNode root = json.createObjectNode();
        root.put("object", "whatsapp_business_account");
        ObjectNode entry = root.putArray("entry").addObject();
        ObjectNode change = entry.putArray("changes").addObject();
        ObjectNode value = change.putObject("value");
        ObjectNode message = value.putArray("messages").addObject();
        message.put("from", from);
        message.put("id", "wamid.t1");
        message.put("type", "text");
        ObjectNode text = message.putObject("text");
        text.put("body", body);
        return json.writeValueAsString(root);
    }

    /** Randevu kaydetme yardımcı metodu (telefon parametreli). */
    private Appointment save(LocalDateTime start, AppointmentStatus status, String phone) {
        business = businesses.findById(business.getId()).orElseThrow();
        Appointment a = new Appointment();
        a.setBusiness(business);
        a.setStaff(staff);
        a.setCustomerName("Mehmet Kaya");
        a.setCustomerPhone(phone);
        a.setStartTime(start.truncatedTo(ChronoUnit.MINUTES));
        a.setEndTime(start.plusMinutes(30));
        a.setDurationMinutes(30);
        a.setTotalPrice(new BigDecimal("300"));
        a.setStatus(status);
        a.setSource(AppointmentSource.MANUAL);
        a.setManageToken(UUID.randomUUID().toString().replace("-", ""));
        return appointments.save(a);
    }

    /** Belirli bir randevuya ait customer_messages satırlarını getirir. */
    private List<CustomerMessage> rows(Appointment a) {
        return messages.findAll().stream()
                .filter(m -> a.getId().equals(m.getAppointmentId()))
                .toList();
    }

    private JsonNode read(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }

    /** Sahte WhatsApp Gateway: gönderilen şablonları ve metinleri bellekte tutar. */
    static class FakeGateway implements WhatsAppGateway {
        final List<WhatsAppTemplate> sent = new CopyOnWriteArrayList<>();
        final List<String[]> texts = new CopyOnWriteArrayList<>();

        @Override
        public Optional<String> send(WhatsAppTemplate t) {
            sent.add(t);
            return Optional.of("wamid." + sent.size() + "." + System.nanoTime());
        }

        @Override
        public Optional<String> sendText(String to, String body) {
            texts.add(new String[]{to, body});
            return Optional.of("wamid.t" + texts.size());
        }
    }

    @TestConfiguration
    static class FakeConfig {
        @Bean
        @Primary
        FakeGateway fakeGateway() {
            return new FakeGateway();
        }
    }

    @Test
    void isletmeKapatinca_atlanir() throws Exception {
        LocalDateTime t = LocalDateTime.now().plusDays(5).withHour(11).withMinute(0).withSecond(0).withNano(0);
        Appointment a = save(t, AppointmentStatus.CONFIRMED, "5391112270");

        // WhatsApp kapat
        String resp = mvc.perform(put("/api/owner/business").header("Authorization", owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"whatsappEnabled\":false}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(json.readTree(resp).get("whatsappEnabled").asBoolean()).isFalse();
        // Test ortamında hat açık (TestPropertySource): uygulama ayarı gösterebilir
        assertThat(json.readTree(resp).get("whatsappAvailable").asBoolean()).isTrue();
        // Randevu formu: işletme kapattığı için "istemiyorum" kutusu gösterilmez
        String pub = mvc.perform(get("/api/public/businesses/" + business.getSlug()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(json.readTree(pub).get("whatsappMessages").asBoolean()).isFalse();

        // İşletmeyi yeniden oku (setup'taki business eski kalabilir)
        business = businesses.findById(business.getId()).orElseThrow();

        jobs.confirmations(LocalDateTime.now());

        List<CustomerMessage> rows = rows(a);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).getStatus()).isEqualTo("SKIPPED");
        assertThat(gateway.sent).noneMatch(tpl -> "5391112270".equals(tpl.to()));

        // WhatsApp aç
        mvc.perform(put("/api/owner/business").header("Authorization", owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"whatsappEnabled\":true}"))
                .andExpect(status().isOk());
        String pub2 = mvc.perform(get("/api/public/businesses/" + business.getSlug()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(json.readTree(pub2).get("whatsappMessages").asBoolean()).isTrue();

        jobs.confirmations(LocalDateTime.now());

        // Eski randevuya toplu mesaj gitmez (rows hala 1)
        assertThat(rows(a)).hasSize(1);
    }

    @Test
    void randevudaIstemedi_atlanir() throws Exception {
        LocalDateTime t = LocalDateTime.now().plusDays(5).withHour(11).withMinute(0).withSecond(0).withNano(0);
        Appointment a = save(t, AppointmentStatus.CONFIRMED, "5391112271");
        a.setWhatsappOptOut(true);
        a = appointments.save(a);

        jobs.confirmations(LocalDateTime.now());

        List<CustomerMessage> rows = rows(a);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).getStatus()).isEqualTo("SKIPPED");
    }

    @Test
    void istemiyorumDugmesi() throws Exception {
        // Düğme ile opt-out
        webhook(dugme("905391112272", ReplyPayload.OPT_OUT)).andExpect(status().isOk());

        assertThat(optOuts.existsById("5391112272")).isTrue();

        // "BAŞLAT" içeren metin gitmiş olmalı
        assertThat(gateway.texts).anyMatch(arr -> "5391112272".equals(arr[0]) && arr[1].contains("BAŞLAT"));

        // Aynı istek tekrar -> metin sayısı hala 1
        int oncekiSayi = gateway.texts.size();
        webhook(dugme("905391112272", ReplyPayload.OPT_OUT)).andExpect(status().isOk());
        assertThat(gateway.texts).hasSize(oncekiSayi);

        // Randevu oluştur ve onay mesajı denenmesi
        LocalDateTime t = LocalDateTime.now().plusDays(5).withHour(11).withMinute(0).withSecond(0).withNano(0);
        Appointment a = save(t, AppointmentStatus.CONFIRMED, "5391112272");
        jobs.confirmations(LocalDateTime.now());

        List<CustomerMessage> rows = rows(a);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).getStatus()).isEqualTo("SKIPPED");
    }

    @Test
    void baslatYazinca_acilir() throws Exception {
        // "İSTEMİYORUM" yazınca opt-out
        webhook(metin("905391112273", "İSTEMİYORUM")).andExpect(status().isOk());
        assertThat(optOuts.existsById("5391112273")).isTrue();

        // "Başlat" yazınca opt-out kalkar
        webhook(metin("905391112273", "Başlat")).andExpect(status().isOk());
        assertThat(optOuts.existsById("5391112273")).isFalse();

        // "yeniden açıldı" içeren metin gitmiş
        assertThat(gateway.texts).anyMatch(arr -> "5391112273".equals(arr[0]) && arr[1].contains("yeniden açıldı"));

        // Randevu oluştur ve onay mesajı denenmesi -> SENT olmalı
        LocalDateTime t = LocalDateTime.now().plusDays(5).withHour(11).withMinute(0).withSecond(0).withNano(0);
        Appointment a = save(t, AppointmentStatus.CONFIRMED, "5391112273");
        jobs.confirmations(LocalDateTime.now());

        List<CustomerMessage> rows = rows(a);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).getStatus()).isEqualTo("SENT");
    }

    @Test
    void cevapRandevuyaYazilir() throws Exception {
        LocalDateTime t = LocalDateTime.now().plusDays(5).withHour(11).withMinute(0).withSecond(0).withNano(0);
        Appointment a = save(t, AppointmentStatus.CONFIRMED, "5391112274");

        String payload = ReplyPayload.create("test-secret", a.getId(), ReplyPayload.Action.GELIYORUM, a.getStartTime());
        webhook(dugme("905391112274", payload)).andExpect(status().isOk());

        Appointment refreshed = appointments.findById(a.getId()).orElseThrow();
        assertThat(refreshed.getCustomerReply()).isEqualTo("GELIYORUM");
        assertThat(refreshed.getCustomerReplyFor()).isEqualTo(a.getStartTime());
    }

    @Test
    void formdaIstemiyorum() throws Exception {
        // ManageLinkExpiryTest kalıbı: servis oluştur, public randevu isteği
        long serviceId = json.readTree(mvc.perform(post("/api/owner/services").header("Authorization", owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Kesim\",\"price\":300,\"durationMinutes\":30,\"sortOrder\":0}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();

        String slug = business.getSlug();
        // Pazar kapalı gün: randevu pazara düşmesin (ManageLinkExpiryTest kalıbı)
        LocalDateTime gun = LocalDateTime.now().plusDays(2).withHour(10).withMinute(0).withSecond(0).withNano(0);
        if (gun.getDayOfWeek() == java.time.DayOfWeek.SUNDAY) gun = gun.plusDays(1);
        String token = json.readTree(mvc.perform(post("/api/public/businesses/" + slug + "/appointments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"staffId\":null,\"serviceIds\":[" + serviceId + "],\"startTime\":\"" +
                                gun +
                                "\",\"customerName\":\"Veli\",\"customerPhone\":\"05391112275\",\"whatsappOptOut\":true}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("manageToken").asText();

        // manageToken ile randevuyu bul ve whatsappOptOut kontrol et
        List<Appointment> all = appointments.findAll();
        Appointment found = all.stream()
                .filter(ap -> token.equals(ap.getManageToken()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Randevu bulunamadı: " + token));
        assertThat(found.isWhatsappOptOut()).isTrue();
    }
}
