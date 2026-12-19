package com.bunyaminbanazili.berberrandevusistemi;

import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.CustomerMessage;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentSource;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus;
import com.bunyaminbanazili.berberrandevusistemi.notification.whatsapp.ReplyPayload;
import com.bunyaminbanazili.berberrandevusistemi.notification.whatsapp.WhatsAppGateway;
import com.bunyaminbanazili.berberrandevusistemi.notification.whatsapp.WhatsAppTemplate;
import com.bunyaminbanazili.berberrandevusistemi.repository.AppointmentRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.CustomerMessageRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.StaffRepository;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** WhatsApp webhook (doğrulama, imza, düğme cevapları, durum güncellemeleri) testleri. */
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
@Import(WhatsAppWebhookTest.FakeConfig.class)
class WhatsAppWebhookTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired CustomerMessageRepository messages;
    @Autowired AppointmentRepository appointments;
    @Autowired BusinessRepository businesses;
    @Autowired StaffRepository staffRepository;
    @Autowired FakeGateway gateway;

    Business business;
    Staff staff;

    @BeforeEach
    void setup() throws Exception {
        String admin = "Bearer " + read(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"admin@test.com\",\"password\":\"admin12345\"}"))
                .andExpect(status().isOk())).get("accessToken").asText();
        String email = "webhooktest" + System.nanoTime() + "@test.com";
        long businessId = read(mvc.perform(post("/api/admin/businesses").header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"businessName\":\"Webhook Test Kuafor\",\"ownerFullName\":\"Ali Usta\",\"ownerEmail\":\"" + email
                        + "\",\"ownerPassword\":\"guclu-sifre-1x7\",\"ownerPhone\":\"05391112246\",\"subscriptionYears\":1}"))
                .andExpect(status().isCreated())).get("id").asLong();
        business = businesses.findById(businessId).orElseThrow();
        staff = staffRepository.findByBusinessIdOrderBySortOrderAscIdAsc(businessId).get(0);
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

    /** Mesaj durumu (statuses) webhook gövdesi. */
    private String durum(String waId, String st) throws Exception {
        ObjectNode root = json.createObjectNode();
        root.put("object", "whatsapp_business_account");
        root.putArray("entry").addObject()
                .putArray("changes").addObject()
                .putObject("value")
                .putArray("statuses").addObject()
                .put("id", waId)
                .put("status", st);
        return json.writeValueAsString(root);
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

    /** Randevu kaydetme yardımcı metodu (telefon parametreli). */
    private Appointment save(LocalDateTime start, AppointmentStatus status, String phone) {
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
    void dogrulama() throws Exception {
        // Geçerli token
        mvc.perform(get("/api/public/whatsapp/webhook")
                        .param("hub.mode", "subscribe")
                        .param("hub.verify_token", "dogrula-123")
                        .param("hub.challenge", "987"))
                .andExpect(status().isOk())
                .andExpect(content().string("987"));

        // Yanlış token
        mvc.perform(get("/api/public/whatsapp/webhook")
                        .param("hub.mode", "subscribe")
                        .param("hub.verify_token", "yanlis")
                        .param("hub.challenge", "987"))
                .andExpect(status().isForbidden());
    }

    @Test
    void imzasizReddedilir() throws Exception {
        LocalDateTime start = LocalDateTime.now().plusDays(3).withHour(10).withMinute(0).withSecond(0).withNano(0);
        Appointment a = save(start, AppointmentStatus.CONFIRMED, "5391112260");
        String payload = ReplyPayload.create("test-secret", a.getId(), ReplyPayload.Action.GELIYORUM, a.getStartTime());
        String body = dugme("905391112260", payload);

        // Yanlış imza
        mvc.perform(post("/api/public/whatsapp/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body.getBytes(StandardCharsets.UTF_8))
                        .header("X-Hub-Signature-256", "sha256=deadbeef"))
                .andExpect(status().isForbidden());
    }

    @Test
    void geliyorum() throws Exception {
        LocalDateTime start = LocalDateTime.now().plusDays(3).withHour(10).withMinute(0).withSecond(0).withNano(0);
        Appointment a = save(start, AppointmentStatus.CONFIRMED, "5391112260");
        String payload = ReplyPayload.create("test-secret", a.getId(), ReplyPayload.Action.GELIYORUM, a.getStartTime());

        // İlk istek
        webhook(dugme("905391112260", payload)).andExpect(status().isOk());

        List<CustomerMessage> rows = rows(a);
        assertThat(rows).hasSize(1);
        CustomerMessage reply = rows.get(0);
        assertThat(reply.getType()).isEqualTo("REPLY");
        assertThat(reply.getStatus()).isEqualTo("GELIYORUM");
        assertThat(reply.getAppointmentStart()).isEqualTo(a.getStartTime());

        // Randevu hala CONFIRMED
        Appointment refreshed = appointments.findById(a.getId()).orElseThrow();
        assertThat(refreshed.getStatus()).isEqualTo(AppointmentStatus.CONFIRMED);

        // Müşteriye "Teşekkürler" içeren metin gitmiş
        assertThat(gateway.texts).anyMatch(arr -> "5391112260".equals(arr[0]) && arr[1].contains("Teşekkürler"));

        // Aynı istek tekrar gönderilirse REPLY kaydı hala 1
        webhook(dugme("905391112260", payload)).andExpect(status().isOk());
        assertThat(rows(a)).hasSize(1);
    }

    @Test
    void gelemiyorumIptalEder() throws Exception {
        LocalDateTime start = LocalDateTime.now().plusDays(3).withHour(10).withMinute(0).withSecond(0).withNano(0);
        Appointment a = save(start, AppointmentStatus.CONFIRMED, "5391112261");
        String payload = ReplyPayload.create("test-secret", a.getId(), ReplyPayload.Action.GELEMIYORUM, a.getStartTime());

        webhook(dugme("905391112261", payload)).andExpect(status().isOk());

        // Randevu CANCELED
        Appointment refreshed = appointments.findById(a.getId()).orElseThrow();
        assertThat(refreshed.getStatus()).isEqualTo(AppointmentStatus.CANCELED);

        // REPLY kaydı GELEMIYORUM
        List<CustomerMessage> rows = rows(a);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).getStatus()).isEqualTo("GELEMIYORUM");

        // Müşteriye "Randevunuz iptal edildi" içeren metin
        assertThat(gateway.texts).anyMatch(arr -> "5391112261".equals(arr[0]) && arr[1].contains("Randevunuz iptal edildi"));
    }

    @Test
    void gecGelemiyorumIptalEtmez() throws Exception {
        // 1 saat sonrası (cancelMinHours = 24 saatten az)
        LocalDateTime start = LocalDateTime.now().plusHours(1).withSecond(0).withNano(0);
        Appointment a = save(start, AppointmentStatus.CONFIRMED, "5391112262");
        String payload = ReplyPayload.create("test-secret", a.getId(), ReplyPayload.Action.GELEMIYORUM, a.getStartTime());

        webhook(dugme("905391112262", payload)).andExpect(status().isOk());

        // Randevu hala CONFIRMED
        Appointment refreshed = appointments.findById(a.getId()).orElseThrow();
        assertThat(refreshed.getStatus()).isEqualTo(AppointmentStatus.CONFIRMED);

        // REPLY kaydı GELEMIYORUM
        List<CustomerMessage> rows = rows(a);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).getStatus()).isEqualTo("GELEMIYORUM");

        // Müşteriye "otomatik iptal edemedik" içeren metin
        assertThat(gateway.texts).anyMatch(arr -> "5391112262".equals(arr[0]) && arr[1].contains("otomatik iptal edemedik"));
    }

    @Test
    void baskaTelefonYokSayilir() throws Exception {
        LocalDateTime start = LocalDateTime.now().plusDays(3).withHour(10).withMinute(0).withSecond(0).withNano(0);
        Appointment a = save(start, AppointmentStatus.CONFIRMED, "5391112263");
        String payload = ReplyPayload.create("test-secret", a.getId(), ReplyPayload.Action.GELEMIYORUM, a.getStartTime());

        // Farklı bir telefon numarasından geliyor
        webhook(dugme("905391119999", payload)).andExpect(status().isOk());

        // Randevu hala CONFIRMED
        Appointment refreshed = appointments.findById(a.getId()).orElseThrow();
        assertThat(refreshed.getStatus()).isEqualTo(AppointmentStatus.CONFIRMED);

        // Hiç REPLY kaydı oluşmamış
        assertThat(rows(a)).isEmpty();
    }

    @Test
    void sahtePayloadYokSayilir() throws Exception {
        LocalDateTime start = LocalDateTime.now().plusDays(3).withHour(10).withMinute(0).withSecond(0).withNano(0);
        Appointment a = save(start, AppointmentStatus.CONFIRMED, "5391112264");
        // Yanlış anahtarla imzalanmış payload
        String payload = ReplyPayload.create("baska-anahtar", a.getId(), ReplyPayload.Action.GELEMIYORUM, a.getStartTime());

        webhook(dugme("905391112264", payload)).andExpect(status().isOk());

        // Randevu hala CONFIRMED
        Appointment refreshed = appointments.findById(a.getId()).orElseThrow();
        assertThat(refreshed.getStatus()).isEqualTo(AppointmentStatus.CONFIRMED);

        // Hiç REPLY kaydı oluşmamış
        assertThat(rows(a)).isEmpty();
    }

    @Test
    void durumGuncellenir() throws Exception {
        LocalDateTime start = LocalDateTime.now().plusDays(3).withHour(10).withMinute(0).withSecond(0).withNano(0);
        Appointment a = save(start, AppointmentStatus.CONFIRMED, "5391112265");

        // Elle CustomerMessage kaydet (CONFIRMATION, status SENT)
        CustomerMessage msg = new CustomerMessage();
        msg.setBusinessId(business.getId());
        msg.setAppointmentId(a.getId());
        msg.setType("CONFIRMATION");
        msg.setAppointmentStart(a.getStartTime());
        msg.setWaMessageId("wamid.durum1");
        msg.setStatus("SENT");
        LocalDateTime now = LocalDateTime.now();
        msg.setCreatedAt(now);
        msg.setUpdatedAt(now);
        messages.save(msg);

        // Status "read" gövdesi
        String readBody = durum("wamid.durum1", "read");

        webhook(readBody).andExpect(status().isOk());

        // Kayıt READ olmalı
        CustomerMessage updated = messages.findByWaMessageId("wamid.durum1").orElseThrow();
        assertThat(updated.getStatus()).isEqualTo("READ");

        // Sonra "delivered" gelsin (geri düşmemeli)
        String deliveredBody = durum("wamid.durum1", "delivered");

        webhook(deliveredBody).andExpect(status().isOk());

        // Hala READ
        CustomerMessage stillRead = messages.findByWaMessageId("wamid.durum1").orElseThrow();
        assertThat(stillRead.getStatus()).isEqualTo("READ");
    }
}
