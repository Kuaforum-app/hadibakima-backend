package com.bunyaminbanazili.berberrandevusistemi;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import com.bunyaminbanazili.berberrandevusistemi.account.MailMessage;
import com.bunyaminbanazili.berberrandevusistemi.account.Mailer;
import com.bunyaminbanazili.berberrandevusistemi.notification.PushGateway;
import com.bunyaminbanazili.berberrandevusistemi.notification.PushMessage;
import com.bunyaminbanazili.berberrandevusistemi.notification.RequestJobs;
import com.bunyaminbanazili.berberrandevusistemi.privacy.DataRetentionJob;
import com.bunyaminbanazili.berberrandevusistemi.sms.SmsGateway;
import com.bunyaminbanazili.berberrandevusistemi.sms.SmsMessage;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.Map;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Uçtan uca senaryolar. "Şimdi" 4 Kasım 2026 Çarşamba 08:00 (İstanbul) olarak sabitlenmiştir.
 * Örnek veri: usta-berber, Pazar kapalı, 09:00-20:00. Ahmet (sahip) her hizmeti yapar;
 * Mehmet boya yapmaz ve Pazartesi izinli.
 */
@SpringBootTest
@AutoConfigureMockMvc
// Test ayarları her zaman en yüksek öncelikte: ortamda SPRING_PROFILES_ACTIVE=dev kalmış olsa bile
// testler gerçek PostgreSQL'e değil, bellek içi H2'ye bağlanır.
@TestPropertySource(locations = "classpath:application.properties")
class PlatformFlowTest {

    static final ZoneId TR = ZoneId.of("Europe/Istanbul");

    /**
     * Gerçek 1x1 PNG imzası (sihirli baytlar). Sunucu artık dosyanın içeriğine baktığı için
     * testlerde sahte bayt dizisi kullanılamaz.
     */
    static final byte[] PNG_1X1 = {
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
            0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01,
            0x08, 0x06, 0x00, 0x00, 0x00, 0x1F, 0x15, (byte) 0xC4,
            (byte) 0x89, 0x00, 0x00, 0x00, 0x0A, 0x49, 0x44, 0x41,
            0x54, 0x78, (byte) 0x9C, 0x63, 0x00, 0x01, 0x00, 0x00,
            0x05, 0x00, 0x01, 0x0D, 0x0A, 0x2D, (byte) 0xB4, 0x00,
            0x00, 0x00, 0x00, 0x49, 0x45, 0x4E, 0x44, (byte) 0xAE,
            0x42, 0x60, (byte) 0x82
    };

    /** Geçerli MP4 "ftyp" kutusu (isom markası) — 24 bayt. */
    static final byte[] MP4_FTYP = {
            0x00, 0x00, 0x00, 0x18,
            0x66, 0x74, 0x79, 0x70,             // "ftyp"
            0x69, 0x73, 0x6F, 0x6D,             // "isom"
            0x00, 0x00, 0x02, 0x00,
            0x69, 0x73, 0x6F, 0x6D, 0x69, 0x73, 0x6F, 0x32
    };

    @TestConfiguration
    static class FixedClock {
        @Bean
        @Primary
        Clock testClock() {
            return Clock.fixed(LocalDateTime.of(2026, 11, 4, 8, 0).atZone(TR).toInstant(), TR);
        }
    }

    /** Gerçek Expo'ya gitmek yerine gönderilen bildirimleri biriktirir. */
    static class RecordingPushGateway implements PushGateway {
        final List<PushMessage> sent = new CopyOnWriteArrayList<>();

        @Override
        public Set<String> send(PushMessage message) {
            sent.add(message);
            return Set.of();
        }
    }

    @TestConfiguration
    static class TestPush {
        @Bean
        @Primary
        RecordingPushGateway recordingPushGateway() {
            return new RecordingPushGateway();
        }
    }

    /** E-posta göndermek yerine biriktirir (doğrulama / sıfırlama kodlarını testte okumak için). */
    static class RecordingMailer implements Mailer {
        final List<MailMessage> sent = new CopyOnWriteArrayList<>();

        @Override
        public void send(MailMessage message) {
            sent.add(message);
        }
    }

    @TestConfiguration
    static class TestMail {
        @Bean
        @Primary
        RecordingMailer recordingMailer() {
            return new RecordingMailer();
        }
    }

    @Autowired
    RecordingMailer mails;

    /** SMS göndermek yerine biriktirir. */
    static class RecordingSms implements SmsGateway {
        final List<SmsMessage> sent = new CopyOnWriteArrayList<>();

        @Override
        public boolean send(SmsMessage message) {
            sent.add(message);
            return true;
        }
    }

    @TestConfiguration
    static class TestSms {
        @Bean
        @Primary
        RecordingSms recordingSms() {
            return new RecordingSms();
        }
    }

    @Autowired
    RecordingSms smsBox;

    @Autowired
    RecordingPushGateway pushes;

    @Autowired
    RequestJobs requestJobs;

    @Autowired
    DataRetentionJob retentionJob;

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    Map<String, Long> service = new HashMap<>();
    Long ahmetId;
    Long mehmetId;

    @BeforeEach
    void loadIds() throws Exception {
        JsonNode b = read(mvc.perform(get("/api/public/businesses/usta-berber")).andExpect(status().isOk()));
        b.get("services").forEach(s -> service.put(s.get("name").asText(), s.get("id").asLong()));
        for (JsonNode s : b.get("staff")) {
            if (s.get("fullName").asText().startsWith("Ahmet")) ahmetId = s.get("id").asLong();
            else mehmetId = s.get("id").asLong();
        }
    }

    // ------------------------------------------------------------------ müşteri

    @Test
    void publicPageShowsServicesAndStaffWithoutPrivateData() throws Exception {
        JsonNode b = read(mvc.perform(get("/api/public/businesses/usta-berber")).andExpect(status().isOk()));
        assertThat(b.get("services")).hasSize(5);
        assertThat(b.get("staff")).hasSize(2);
        assertThat(b.get("bookingOpen").asBoolean()).isTrue();
        assertThat(b.get("staff").get(0).has("email")).isFalse();
        mvc.perform(get("/api/public/businesses/olmayan")).andExpect(status().isNotFound());
    }

    @Test
    void requestApproveRejectFlow() throws Exception {
        String start = "2026-11-05T10:00:00";
        // Müşteri isteği: onay bekler
        JsonNode r1 = read(book(ahmetId, start, "Saç + Sakal", "0532 111 11 11").andExpect(status().isCreated()));
        assertThat(r1.get("status").asText()).isEqualTo("PENDING");
        assertThat(r1.get("manageToken").asText()).isNotBlank();
        // Bekleyen istek saati kapatmaz: aynı saate ikinci istek gelebilir
        JsonNode r2 = read(book(ahmetId, start, "Saç Kesimi", "05322222222").andExpect(status().isCreated()));

        String owner = login("owner@demo.com");
        JsonNode list = read(mvc.perform(auth(get("/api/panel/appointments")
                .param("from", "2026-11-05").param("staffId", ahmetId.toString()), owner)).andExpect(status().isOk()));
        Long id1 = null, id2 = null;
        for (JsonNode a : list) {
            if (a.get("customerPhone").asText().equals("5321111111")) {
                id1 = a.get("id").asLong();
                // Saç + Sakal tahmini 45 dk -> 60'a yuvarlanmış öneri
                assertThat(a.get("suggestedDurationMinutes").asInt()).isEqualTo(60);
            }
            if (a.get("customerPhone").asText().equals("5322222222")) id2 = a.get("id").asLong();
        }

        // Süre 30 dk'dan kısa olamaz
        approve(owner, id1, 20).andExpect(status().isBadRequest());
        // Berber süreyi belirleyip onaylar
        JsonNode approved = read(approve(owner, id1, 60).andExpect(status().isOk()));
        assertThat(approved.get("status").asText()).isEqualTo("CONFIRMED");
        assertThat(approved.get("endTime").asText()).isEqualTo("2026-11-05T11:00:00");
        // İkinci istek artık o saate onaylanamaz
        approve(owner, id2, 30).andExpect(status().isConflict());
        // Durum ucu ile bekleyen istek süre belirlenmeden onaylanamaz
        mvc.perform(auth(patch("/api/panel/appointments/" + id2 + "/status"), owner)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"CONFIRMED\"}"))
                .andExpect(status().isBadRequest());
        // Reddet
        mvc.perform(auth(patch("/api/panel/appointments/" + id2 + "/reject"), owner)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"O saat dolu, 15:00 uygun\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REJECTED"));

        // Müşteri tarafı
        mvc.perform(get("/api/public/appointments/" + r1.get("manageToken").asText()))
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
        mvc.perform(get("/api/public/appointments/" + r2.get("manageToken").asText()))
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.rejectReason").value("O saat dolu, 15:00 uygun"));

        // Onaylı randevu 10:00-11:00'ı kapattı
        JsonNode slots = read(mvc.perform(get("/api/public/businesses/usta-berber/availability")
                .param("serviceIds", service.get("Saç Kesimi").toString())
                .param("date", "2026-11-05").param("staffId", ahmetId.toString())).andExpect(status().isOk()));
        for (JsonNode sl : slots) {
            assertThat(sl.get("time").asText().startsWith("10:")).isFalse();
        }
        book(ahmetId, "2026-11-05T10:30:00", "Saç Kesimi", "05323333333").andExpect(status().isConflict());
        // "Fark etmez": o saatte boş bir berber (Mehmet) olduğu için istek alınır ama berberi sahip atar
        JsonNode any = read(book(null, "2026-11-05T10:30:00", "Saç Kesimi", "+90 532 444 44 44").andExpect(status().isCreated()));
        assertThat(any.get("staffAssigned").asBoolean()).isFalse();
        assertThat(any.get("staffName").isNull()).isTrue();

        // Çalışan bu isteği görmez; sahip görür ve "berber seçilmedi" olarak işaretlidir
        JsonNode mehmetList = read(mvc.perform(auth(get("/api/panel/appointments").param("from", "2026-11-05"),
                login("mehmet@demo.com"))).andExpect(status().isOk()));
        assertThat(mehmetList.toString()).doesNotContain("5324444444");
        JsonNode ownerList = read(mvc.perform(auth(get("/api/panel/appointments").param("from", "2026-11-05"), owner))
                .andExpect(status().isOk()));
        JsonNode unassigned = null;
        for (JsonNode a : ownerList) if ("5324444444".equals(a.get("customerPhone").asText())) unassigned = a;
        assertThat(unassigned).isNotNull();
        assertThat(unassigned.get("staffAssigned").asBoolean()).isFalse();
        String url = "/api/panel/appointments/" + unassigned.get("id").asLong() + "/approve";

        // Berber seçmeden onaylanamaz; dolu berbere (Ahmet 10:00-11:00) atanamaz; boş berbere atanır
        mvc.perform(auth(patch(url), owner).contentType(MediaType.APPLICATION_JSON).content("{\"durationMinutes\":30}"))
                .andExpect(status().isBadRequest());
        mvc.perform(auth(patch(url), owner).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"durationMinutes\":30,\"staffId\":" + ahmetId + "}"))
                .andExpect(status().isConflict());
        mvc.perform(auth(patch(url), owner).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"durationMinutes\":30,\"staffId\":" + mehmetId + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.staffName").value("Mehmet Kaya"))
                .andExpect(jsonPath("$.staffAssigned").value(true));
        mvc.perform(get("/api/public/appointments/" + any.get("manageToken").asText()))
                .andExpect(jsonPath("$.staffName").value("Mehmet Kaya"))
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
    }

    @Test
    void bookingRules() throws Exception {
        // Mehmet boya yapmıyor
        book(mehmetId, "2026-11-05T11:00:00", "Saç Boyama", "05321231212").andExpect(status().isBadRequest());
        // Kapanış sonrası
        book(ahmetId, "2026-11-05T19:45:00", "Saç Kesimi", "05321231212").andExpect(status().isConflict());
        // Pazar kapalı
        book(ahmetId, "2026-11-08T11:00:00", "Saç Kesimi", "05321231212").andExpect(status().isConflict());
        // Mehmet Pazartesi izinli
        book(mehmetId, "2026-11-09T11:00:00", "Saç Kesimi", "05321231212").andExpect(status().isConflict());
        // Geçmiş saat
        book(ahmetId, "2026-11-04T07:00:00", "Saç Kesimi", "05321231212").andExpect(status().isConflict());
        // Geçersiz telefon / eksik alan
        book(ahmetId, "2026-11-05T12:00:00", "Saç Kesimi", "123").andExpect(status().isBadRequest());
        mvc.perform(post("/api/public/businesses/usta-berber/appointments")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"serviceIds\":[]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors").exists());
    }

    @Test
    void availabilityListsSlotsAndDays() throws Exception {
        JsonNode slots = read(mvc.perform(get("/api/public/businesses/usta-berber/availability")
                .param("serviceIds", service.get("Saç Boyama").toString())
                .param("date", "2026-11-07")).andExpect(status().isOk()));
        // Sadece Ahmet boya yapar: her slotta tek berber
        assertThat(slots.size()).isGreaterThan(10);
        slots.forEach(s -> assertThat(s.get("staffIds")).hasSize(1));

        JsonNode days = read(mvc.perform(get("/api/public/businesses/usta-berber/availability/days")
                .param("serviceIds", service.get("Saç Kesimi").toString())
                .param("days", "7")).andExpect(status().isOk()));
        assertThat(days).hasSize(7);
        JsonNode sunday = StreamSupport.stream(days.spliterator(), false)
                .filter(d -> d.get("date").asText().equals("2026-11-08")).findFirst().orElseThrow();
        assertThat(sunday.get("available").asBoolean()).isFalse();
    }

    @Test
    @DirtiesContext
    void businessOpenUntilMidnightOffersLastSlot() throws Exception {
        // Kapanış "24:00" uygulamadan 23:59 olarak gelir: gece yarısında biten son randevu da alınabilir
        mvc.perform(auth(put("/api/owner/business"), login("owner@demo.com")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"workStartTime\":\"12:00:00\",\"workEndTime\":\"23:59:00\"}")).andExpect(status().isOk());
        JsonNode slots = read(mvc.perform(get("/api/public/businesses/usta-berber/availability")
                .param("serviceIds", service.get("Saç Kesimi").toString())
                .param("date", "2026-11-07")).andExpect(status().isOk()));
        List<String> times = StreamSupport.stream(slots.spliterator(), false).map(x -> x.get("time").asText()).toList();
        assertThat(times.get(0)).startsWith("12:00");
        // Online istek 1 saat ayırır (M8): gece yarısında biten son 1 saatlik aralık 23:00'te başlar
        assertThat(times.get(times.size() - 1)).startsWith("23:00");
    }

    @Test
    @DirtiesContext
    void staffAndOwnerCanDeleteTheirAccounts() throws Exception {
        // Çalışan: yanlış şifreyle silinmez
        String mehmet = login("mehmet@demo.com");
        mvc.perform(auth(post("/api/panel/me/delete-account"), mehmet).contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\":\"yanlis-1\"}")).andExpect(status().isBadRequest());
        // M1: ileri tarihli onaylı randevusu varken hesabını silemez (müşteri sahipsiz kalmasın)
        mvc.perform(auth(post("/api/panel/appointments"), mehmet).contentType(MediaType.APPLICATION_JSON)
                .content("{\"serviceIds\":[" + service.get("Saç Kesimi") + "],\"startTime\":\"2026-12-21T10:00:00\","
                        + "\"customerName\":\"Ileri Musteri\",\"durationMinutes\":30}"))
                .andExpect(status().isCreated());
        mvc.perform(auth(post("/api/panel/me/delete-account"), mehmet).contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\":\"123456\"}")).andExpect(status().isConflict());
        // Onaylı ileri randevularını iptal edince silebilir
        JsonNode mine = read(mvc.perform(auth(get("/api/panel/appointments").param("from", "2026-11-04")
                .param("to", "2027-01-04"), mehmet)).andExpect(status().isOk()));
        for (JsonNode a : mine) {
            if ("CONFIRMED".equals(a.get("status").asText())) {
                mvc.perform(auth(patch("/api/panel/appointments/" + a.get("id").asLong() + "/status"), mehmet)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"CANCELED\"}"))
                        .andExpect(status().isOk());
            }
        }
        mvc.perform(auth(post("/api/panel/me/delete-account"), mehmet).contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\":\"123456\"}")).andExpect(status().isNoContent());
        // Artık giriş yapamaz, işletme sayfasında görünmez
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"mehmet@demo.com\",\"password\":\"123456\"}")).andExpect(status().isUnauthorized());
        JsonNode page = read(mvc.perform(get("/api/public/businesses/usta-berber")).andExpect(status().isOk()));
        assertThat(page.toString()).doesNotContain("Mehmet");

        // Sahip: işletme bütünüyle silinir
        String owner = login("owner@demo.com");
        mvc.perform(auth(post("/api/panel/me/delete-account"), owner).contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\":\"123456\"}")).andExpect(status().isNoContent());
        mvc.perform(get("/api/public/businesses/usta-berber")).andExpect(status().isNotFound());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"owner@demo.com\",\"password\":\"123456\"}")).andExpect(status().isUnauthorized());
        mvc.perform(auth(get("/api/panel/me"), owner)).andExpect(status().isUnauthorized());
    }

    @Test
    void healthCheckIsPublic() throws Exception {
        mvc.perform(get("/api/public/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void robotsAndSitemapListPublishedBusinesses() throws Exception {
        String robots = mvc.perform(get("/paylas/robots.txt")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(robots).contains("Disallow: /r/").contains("Sitemap: https://randevu.test/sitemap.xml");
        String sitemap = mvc.perform(get("/paylas/sitemap.xml")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(sitemap).contains("<loc>https://randevu.test/b/usta-berber</loc>").doesNotContain("/r/");
    }

    @Test
    void customerCancelsWithLinkAndSlotOpensAgain() throws Exception {
        String start = "2026-11-12T15:00:00";
        String token = read(book(ahmetId, start, "Saç Kesimi", "05336667788").andExpect(status().isCreated()))
                .get("manageToken").asText();
        mvc.perform(get("/api/public/appointments/" + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.cancellable").value(true));
        mvc.perform(post("/api/public/appointments/" + token + "/cancel"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELED"));
        mvc.perform(post("/api/public/appointments/" + token + "/cancel")).andExpect(status().isBadRequest());
        book(ahmetId, start, "Saç Kesimi", "05336667799").andExpect(status().isCreated());
    }

    // ------------------------------------------------------------------ berber paneli

    @Test
    void staffSeesOnlyOwnCalendarOwnerSeesAll() throws Exception {
        book(mehmetId, "2026-11-06T11:00:00", "Saç Kesimi", "05341112233").andExpect(status().isCreated());
        Long ahmetAppt = read(panelManual(login("owner@demo.com"), null, "2026-11-06T11:00:00", "Ali Veli", null)
                .andExpect(status().isCreated())).get("id").asLong();

        String mehmet = login("mehmet@demo.com");
        JsonNode mine = read(mvc.perform(auth(get("/api/panel/appointments").param("from", "2026-11-06"), mehmet))
                .andExpect(status().isOk()));
        assertThat(mine).hasSize(1);
        assertThat(mine.get(0).get("staffId").asLong()).isEqualTo(mehmetId);

        // Mehmet, Ahmet'in randevusunu göremez/değiştiremez
        mvc.perform(auth(patch("/api/panel/appointments/" + ahmetAppt + "/status"), mehmet)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"COMPLETED\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(auth(get("/api/panel/appointments").param("from", "2026-11-06").param("staffId", ahmetId.toString()), mehmet))
                .andExpect(status().isForbidden());
        // Mehmet, Ahmet'in takvimine randevu yazamaz
        panelManual(mehmet, ahmetId, "2026-11-06T15:00:00", "X", null).andExpect(status().isForbidden());
        // Mehmet işletme sahibi ekranlarına giremez
        mvc.perform(auth(get("/api/owner/business"), mehmet)).andExpect(status().isForbidden());
        // QR'ı çalışan da görebilir (müşterisine göstermek için); işletme yönetimi yine sahipte
        mvc.perform(auth(get("/api/panel/qr").param("size", "256"), mehmet))
                .andExpect(status().isOk()).andExpect(content().contentType(MediaType.IMAGE_PNG));

        // Sahip herkesi görür
        JsonNode all = read(mvc.perform(auth(get("/api/panel/appointments").param("from", "2026-11-06"), login("owner@demo.com")))
                .andExpect(status().isOk()));
        assertThat(all).hasSize(2);
    }

    @Test
    void manualAppointmentStatusFlowAndDashboard() throws Exception {
        String mehmet = login("mehmet@demo.com");
        // Mesai dışına (açılıştan önce) kendi müşterisi; saat 08:00, randevu 07:45'te başladı (tamamlandı yapılabilsin)
        JsonNode m = read(panelManual(mehmet, null, "2026-11-04T07:45:00", "Kendi Müşterim", "05351234567")
                .andExpect(status().isCreated()));
        assertThat(m.get("source").asText()).isEqualTo("MANUAL");
        assertThat(m.get("customerPhone").asText()).isEqualTo("5351234567");
        // Çakışan manuel randevu
        panelManual(mehmet, null, "2026-11-04T07:50:00", "Başka", null).andExpect(status().isConflict());
        // Süre zorunlu
        mvc.perform(auth(post("/api/panel/appointments"), mehmet).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"serviceIds\":[" + service.get("Saç Kesimi") + "],\"startTime\":\"2026-11-04T22:00:00\",\"customerName\":\"X\"}"))
                .andExpect(status().isBadRequest());

        Long id = m.get("id").asLong();
        String statusUrl = "/api/panel/appointments/" + id + "/status";
        mvc.perform(auth(patch(statusUrl), mehmet).contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"COMPLETED\"}"))
                .andExpect(status().isOk());
        mvc.perform(auth(patch(statusUrl), mehmet).contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"CANCELED\"}"))
                .andExpect(status().isBadRequest());

        JsonNode dash = read(mvc.perform(auth(get("/api/panel/dashboard"), mehmet)).andExpect(status().isOk()));
        assertThat(dash.get("completedToday").asLong()).isEqualTo(1);
        assertThat(dash.get("todayRevenue").decimalValue()).isEqualByComparingTo("300");

        JsonNode ownerDash = read(mvc.perform(auth(get("/api/owner/dashboard"), login("owner@demo.com"))).andExpect(status().isOk()));
        assertThat(ownerDash.get("staffSummaries")).hasSize(2);

        // Müşteri önerisi
        JsonNode customers = read(mvc.perform(auth(get("/api/panel/customers").param("q", "Kendi"), mehmet)).andExpect(status().isOk()));
        assertThat(customers.get(0).get("phone").asText()).isEqualTo("5351234567");

        // Çalışan, sahibin (başka berberin) müşterilerini aramada göremez; sahip görür
        String owner = login("owner@demo.com");
        panelManual(owner, null, "2026-11-04T20:00:00", "Sahibin Müşterisi", "05359998877").andExpect(status().isCreated());
        JsonNode hidden = read(mvc.perform(auth(get("/api/panel/customers").param("q", "Sahibin"), mehmet)).andExpect(status().isOk()));
        assertThat(hidden).isEmpty();
        JsonNode visible = read(mvc.perform(auth(get("/api/panel/customers").param("q", "Sahibin"), owner)).andExpect(status().isOk()));
        assertThat(visible).hasSize(1);

        // Manuel eklemede gün şeridi: Pazar kapalı, Mehmet Pazartesi izinli, Salı açık
        JsonNode days = read(mvc.perform(auth(get("/api/panel/availability/days").param("from", "2026-11-08")
                .param("days", "3").param("durationMinutes", "45"), mehmet)).andExpect(status().isOk()));
        assertThat(days).hasSize(3);
        assertThat(days.get(0).get("available").asBoolean()).isFalse();
        assertThat(days.get(1).get("available").asBoolean()).isFalse();
        assertThat(days.get(2).get("available").asBoolean()).isTrue();
        mvc.perform(auth(get("/api/panel/availability/days").param("staffId", ahmetId.toString()), mehmet))
                .andExpect(status().isForbidden());
    }

    @Test
    void rescheduleChecksConflicts() throws Exception {
        String owner = login("owner@demo.com");
        Long a = read(panelManual(owner, null, "2026-11-13T10:00:00", "A", null)).get("id").asLong();
        read(panelManual(owner, null, "2026-11-13T11:00:00", "B", null));
        String url = "/api/panel/appointments/" + a + "/reschedule";
        mvc.perform(auth(patch(url), owner).contentType(MediaType.APPLICATION_JSON).content("{\"startTime\":\"2026-11-13T10:45:00\"}"))
                .andExpect(status().isConflict());
        // Sahip randevuyu Mehmet'e taşıyabilir
        mvc.perform(auth(patch(url), owner).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"startTime\":\"2026-11-13T11:00:00\",\"staffId\":" + mehmetId + "}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.staffId").value(mehmetId));
    }

    @Test
    void timeBlockClosesOnlineSlots() throws Exception {
        String mehmet = login("mehmet@demo.com");
        mvc.perform(auth(post("/api/panel/blocks"), mehmet).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"startTime\":\"2026-11-10T12:00:00\",\"endTime\":\"2026-11-10T13:00:00\",\"reason\":\"Öğle arası\"}"))
                .andExpect(status().isCreated());
        book(mehmetId, "2026-11-10T12:30:00", "Saç Kesimi", "05361234567").andExpect(status().isConflict());
        book(mehmetId, "2026-11-10T13:00:00", "Saç Kesimi", "05361234567").andExpect(status().isCreated());
    }

    // ------------------------------------------------------------------ sahip + admin

    @Test
    void tenantsAreIsolatedAndSubscriptionIsEnforced() throws Exception {
        String admin = login("admin@test.com", "admin12345");
        JsonNode created = read(mvc.perform(auth(post("/api/admin/businesses"), admin).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"businessName":"Klas Kuaför","ownerFullName":"Ayşe Yılmaz",
                                 "ownerEmail":"ayse@klas.com","ownerPassword":"klas-sifre-1"}"""))
                .andExpect(status().isCreated()));
        assertThat(created.get("slug").asText()).isEqualTo("klas-kuafor");
        assertThat(created.get("publicUrl").asText()).isEqualTo("https://randevu.test/b/klas-kuafor");

        String ayse = login("ayse@klas.com", "klas-sifre-1");
        // Kendi hizmetini kendi fiyatıyla açar (aynı isim başka işletmede de var)
        JsonNode svc = read(mvc.perform(auth(post("/api/owner/services"), ayse).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Saç Kesimi\",\"price\":550,\"durationMinutes\":40}"))
                .andExpect(status().isCreated()));
        JsonNode list = read(mvc.perform(auth(get("/api/owner/services"), ayse)).andExpect(status().isOk()));
        assertThat(list).hasSize(1);

        // Başka işletmenin randevusunu / hizmetini göremez, değiştiremez
        book(ahmetId, "2026-11-14T10:00:00", "Saç Kesimi", "05371112233").andExpect(status().isCreated());
        mvc.perform(auth(put("/api/owner/services/" + service.get("Saç Kesimi")), ayse).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Hack\",\"price\":1,\"durationMinutes\":10}"))
                .andExpect(status().isNotFound());
        JsonNode ayseAppts = read(mvc.perform(auth(get("/api/panel/appointments").param("from", "2026-11-14"), ayse)).andExpect(status().isOk()));
        assertThat(ayseAppts).isEmpty();

        // Müşteri Klas'tan randevu alabilir (sahip berber olarak çalışıyor)
        mvc.perform(post("/api/public/businesses/klas-kuafor/appointments").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"serviceIds\":[" + svc.get("id").asLong() + "],\"startTime\":\"2026-11-05T10:00:00\","
                                + "\"customerName\":\"Zeynep\",\"customerPhone\":\"05381112233\"}"))
                .andExpect(status().isCreated());

        // Abonelik bitince online randevu kapanır
        mvc.perform(auth(patch("/api/admin/businesses/" + created.get("id").asLong()), admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"endsAt\":\"2026-01-01\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.subscriptionActive").value(false));
        mvc.perform(get("/api/public/businesses/klas-kuafor")).andExpect(jsonPath("$.bookingOpen").value(false));
        mvc.perform(post("/api/public/businesses/klas-kuafor/appointments").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"serviceIds\":[" + svc.get("id").asLong() + "],\"startTime\":\"2026-11-05T11:00:00\","
                                + "\"customerName\":\"Zeynep\",\"customerPhone\":\"05381112234\"}"))
                .andExpect(status().isForbidden());

        // Admin dışındakiler admin uçlarına giremez
        mvc.perform(auth(get("/api/admin/businesses"), ayse)).andExpect(status().isForbidden());
    }

    @Test
    void securityAndQr() throws Exception {
        mvc.perform(get("/api/panel/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/panel/me").header("Authorization", "Bearer bozuk.token.degeri"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"owner@demo.com\",\"password\":\"yanlis\"}"))
                .andExpect(status().isUnauthorized());

        String owner = login("owner@demo.com");
        mvc.perform(auth(get("/api/panel/me"), owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("OWNER"))
                .andExpect(jsonPath("$.business.publicUrl").value("https://randevu.test/b/usta-berber"));
        mvc.perform(auth(get("/api/owner/qr"), owner))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG));
    }

    @Test
    void businessSelfRegistersWithTrialAndUploadsMedia() throws Exception {
        String body = "{\"businessName\":\"Fade Studio\",\"fullName\":\"Can Demir\",\"email\":\"Can@Fade.com\","
                + "\"password\":\"fade-sifre-1\",\"phoneNumber\":\"05391112233\"}";
        // Zayıf şifreyle kayıt olmaz; neden reddedildiği söylenir
        String weak = body.replace("fade-sifre-1", "berber123");
        String why = mvc.perform(post("/api/auth/register-business").contentType(MediaType.APPLICATION_JSON).content(weak))
                .andExpect(status().isBadRequest()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(why).contains("yaygın");
        JsonNode reg = read(mvc.perform(post("/api/auth/register-business").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()));

        // Yabancı numaralı müşteri de istek gönderebilir (ülke koduyla saklanır, SMS gitmez)
        JsonNode foreign = read(book(ahmetId, "2026-11-27T10:00:00", "Saç Kesimi", "+49 151 2345 6789").andExpect(status().isCreated()));
        assertThat(foreign.get("manageToken").asText()).isNotBlank();
        JsonNode friday = read(mvc.perform(auth(get("/api/panel/appointments").param("from", "2026-11-27"), login("owner@demo.com")))
                .andExpect(status().isOk()));
        assertThat(friday.toString()).contains("+4915123456789");
        assertThat(reg.get("role").asText()).isEqualTo("OWNER");
        assertThat(reg.get("trial").asBoolean()).isTrue();
        assertThat(reg.get("subscriptionActive").asBoolean()).isTrue();
        assertThat(reg.get("businessSlug").asText()).isEqualTo("fade-studio");
        assertThat(reg.get("subscriptionEndsAt").asText()).isEqualTo("2026-11-18");
        assertThat(reg.get("emailVerified").asBoolean()).isFalse();
        assertThat(reg.get("businessPublished").asBoolean()).isFalse();
        // Aynı e-postayla ikinci kayıt
        mvc.perform(post("/api/auth/register-business").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict());

        String token = reg.get("accessToken").asText();
        // Fotoğraf + video yükle (gerçek dosya imzaları: sunucu artık içeriğe bakıyor)
        JsonNode biz = read(mvc.perform(auth(multipart("/api/owner/business/media")
                        .file(new MockMultipartFile("files", "dukkan.png", "image/png", PNG_1X1))
                        .file(new MockMultipartFile("files", "tanitim.mp4", "video/mp4", MP4_FTYP)), token))
                .andExpect(status().isOk()));
        assertThat(biz.get("galleryImages")).hasSize(1);
        assertThat(biz.get("videos")).hasSize(1);
        assertThat(biz.get("trial").asBoolean()).isTrue();
        // İzin verilmeyen dosya türü
        mvc.perform(auth(multipart("/api/owner/business/media")
                        .file(new MockMultipartFile("files", "x.html", "text/html", new byte[]{1})), token))
                .andExpect(status().isBadRequest());
        // Uzantı "jpg" ama içerik HTML: uzantıya güvenilmez, içerik reddedilir (depolanmış XSS koruması)
        mvc.perform(auth(multipart("/api/owner/business/media")
                        .file(new MockMultipartFile("files", "foto.jpg", "image/jpeg",
                                "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8))), token))
                .andExpect(status().isBadRequest());
        // Uzantı "jpg" ama içerik PNG: uzantı/içerik uyuşmazlığı da reddedilir
        mvc.perform(auth(multipart("/api/owner/business/media")
                        .file(new MockMultipartFile("files", "foto.jpg", "image/jpeg", PNG_1X1)), token))
                .andExpect(status().isBadRequest());

        // E-posta doğrulanmadan sayfa müşteriye kapalı (sahte kayıtlar görünmesin)
        mvc.perform(get("/api/public/businesses/fade-studio")).andExpect(status().isNotFound());
        String code = awaitCode("can@fade.com", "doğrulama");
        // Hemen yeni kod istenemez
        mvc.perform(auth(post("/api/auth/resend-verification"), token)).andExpect(status().isTooManyRequests());
        // Yanlış kod
        mvc.perform(auth(post("/api/auth/verify-email"), token).contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"" + wrong(code) + "\"}")).andExpect(status().isBadRequest());
        JsonNode verified = read(mvc.perform(auth(post("/api/auth/verify-email"), token).contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"" + code + "\"}")).andExpect(status().isOk()));
        assertThat(verified.get("emailVerified").asBoolean()).isTrue();
        assertThat(verified.get("businessPublished").asBoolean()).isTrue();
        assertThat(verified.get("accessToken").asText()).isEqualTo(token);

        // Müşteri linke tıklayınca profili görür
        JsonNode pub = read(mvc.perform(get("/api/public/businesses/fade-studio")).andExpect(status().isOk()));
        assertThat(pub.get("galleryImages")).hasSize(1);
        assertThat(pub.get("bookingOpen").asBoolean()).isTrue();

        // Medya silme
        String imageUrl = biz.get("galleryImages").get(0).asText();
        mvc.perform(auth(delete("/api/owner/business/media").param("url", imageUrl), token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.galleryImages").isEmpty());

        // Berber portfolyosu
        mvc.perform(auth(multipart("/api/panel/me/portfolio")
                        .file(new MockMultipartFile("files", "fade.png", "image/png", PNG_1X1)), token))
                .andExpect(status().isOk());

        // Yönetici ödeme gelince 1 yıl uzatır -> deneme biter
        String admin = login("admin@test.com", "admin12345");
        JsonNode all = read(mvc.perform(auth(get("/api/admin/businesses"), admin)).andExpect(status().isOk()));
        Long fadeId = null;
        for (JsonNode b : all) if (b.get("slug").asText().equals("fade-studio")) fadeId = b.get("id").asLong();
        mvc.perform(auth(patch("/api/admin/businesses/" + fadeId), admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"extendYears\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trial").value(false))
                .andExpect(jsonPath("$.subscriptionEndsAt").value("2027-11-18"));
    }

    // ------------------------------------------------------------------ yardımcılar

    private org.springframework.test.web.servlet.ResultActions approve(String token, Long id, int minutes) throws Exception {
        return mvc.perform(auth(patch("/api/panel/appointments/" + id + "/approve"), token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"durationMinutes\":" + minutes + "}"));
    }

    // ------------------------------------------------------------------ bildirimler

    @Test
    void pushNotificationsGoToStaffAndOwner() throws Exception {
        String owner = login("owner@demo.com");
        String mehmet = login("mehmet@demo.com");
        registerDevice(owner, "ExponentPushToken[owner-phone]").andExpect(status().isNoContent());
        registerDevice(mehmet, "ExponentPushToken[mehmet-phone]").andExpect(status().isNoContent());
        // Tekrar kaydetmek zararsız
        registerDevice(mehmet, "ExponentPushToken[mehmet-phone]").andExpect(status().isNoContent());
        mvc.perform(post("/api/panel/devices").contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"x\"}"))
                .andExpect(status().isUnauthorized());

        // Mehmet'e gelen istek: Mehmet + sahip bildirim alır
        JsonNode r = read(book(mehmetId, "2026-11-13T16:00:00", "Saç Kesimi", "05327770001").andExpect(status().isCreated()));
        PushMessage m = awaitPush("2026-11-13", "Yeni randevu isteği");
        assertThat(m.tokens()).containsExactlyInAnyOrder("ExponentPushToken[owner-phone]", "ExponentPushToken[mehmet-phone]");
        assertThat(m.body()).contains("Test Müşteri").contains("13 Kasım Cuma 16:00").contains("Saç Kesimi");
        assertThat(m.data().get("type")).isEqualTo("REQUEST");

        // Sahibe gelen istek: Mehmet almaz
        book(ahmetId, "2026-11-13T17:00:00", "Saç Kesimi", "05327770002").andExpect(status().isCreated());
        PushMessage m2 = awaitPush("2026-11-13", "17:00");
        assertThat(m2.tokens()).containsExactly("ExponentPushToken[owner-phone]");

        // Müşteri iptal edince haber verilir
        mvc.perform(post("/api/public/appointments/" + r.get("manageToken").asText() + "/cancel")).andExpect(status().isOk());
        assertThat(awaitPush("2026-11-13", "Randevu iptal edildi").tokens()).contains("ExponentPushToken[mehmet-phone]");

        // Çıkış yapan telefona artık gitmez
        mvc.perform(auth(delete("/api/panel/devices").param("token", "ExponentPushToken[mehmet-phone]"), mehmet))
                .andExpect(status().isNoContent());
        book(mehmetId, "2026-11-13T18:00:00", "Saç Kesimi", "05327770003").andExpect(status().isCreated());
        assertThat(awaitPush("2026-11-13", "18:00").tokens()).containsExactly("ExponentPushToken[owner-phone]");
    }

    // ------------------------------------------------------------------ çalışan daveti

    @Test
    @DirtiesContext(methodMode = DirtiesContext.MethodMode.AFTER_METHOD)
    void staffJoinsWithInviteCodeAndIsBoundToBusiness() throws Exception {
        String owner = login("owner@demo.com");
        String mehmet = login("mehmet@demo.com");

        // Sadece sahip davet oluşturabilir
        mvc.perform(auth(post("/api/owner/invites"), mehmet).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());

        JsonNode inv = read(mvc.perform(auth(post("/api/owner/invites"), owner).contentType(MediaType.APPLICATION_JSON)
                .content("{\"fullName\":\"Can Demir\"}")).andExpect(status().isCreated()));
        String code = inv.get("code").asText();
        assertThat(code).hasSize(6);
        assertThat(inv.get("displayCode").asText()).isEqualTo(code.substring(0, 3) + "-" + code.substring(3));
        assertThat(inv.get("link").asText()).isEqualTo("https://randevu.test/davet/" + inv.get("displayCode").asText());
        JsonNode pending = read(mvc.perform(auth(get("/api/owner/invites"), owner)).andExpect(status().isOk()));
        assertThat(pending).hasSize(1);

        // Berber kodu küçük harf ve tireyle de girebilir; işletme adı ve önerilen isim gelir (giriş yok)
        String typed = inv.get("displayCode").asText().toLowerCase();
        JsonNode preview = read(mvc.perform(get("/api/auth/invites/" + typed)).andExpect(status().isOk()));
        assertThat(preview.get("businessName").asText()).isEqualTo("Usta Berber");
        assertThat(preview.get("fullName").asText()).isEqualTo("Can Demir");
        mvc.perform(get("/api/auth/invites/ABCDEF")).andExpect(status().isNotFound());

        // Var olan e-postayla katılamaz
        mvc.perform(post("/api/auth/join").contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"" + typed + "\",\"fullName\":\"Can Demir\",\"email\":\"mehmet@demo.com\",\"password\":\"can-sifre-1\"}"))
                .andExpect(status().isConflict());

        JsonNode joined = read(mvc.perform(post("/api/auth/join").contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"" + typed + "\",\"fullName\":\"Can Demir\",\"email\":\"Can@Demo.com\",\"password\":\"can-sifre-1\"}"))
                .andExpect(status().isCreated()));
        assertThat(joined.get("role").asText()).isEqualTo("STAFF");
        assertThat(joined.get("businessName").asText()).isEqualTo("Usta Berber");
        assertThat(joined.get("emailVerified").asBoolean()).isFalse();
        assertThat(mails.sent.stream().anyMatch(m -> m.to().equals("can@demo.com"))).isTrue();

        // Kendi şifresiyle girebilir, çalışan yetkisi var ama sahip yetkisi yok
        String can = login("can@demo.com", "can-sifre-1");
        mvc.perform(auth(get("/api/panel/me"), can)).andExpect(status().isOk());
        mvc.perform(auth(get("/api/owner/business"), can)).andExpect(status().isForbidden());

        // Sahibin listesinde görünür; müşteri sayfasında da berber olarak çıkar
        JsonNode staff = read(mvc.perform(auth(get("/api/owner/staff"), owner)).andExpect(status().isOk()));
        assertThat(staff.toString()).contains("Can Demir");
        JsonNode pub = read(mvc.perform(get("/api/public/businesses/usta-berber")).andExpect(status().isOk()));
        assertThat(pub.get("staff")).hasSize(3);

        // Kod tek kullanımlık; bekleyenlerden düşer
        mvc.perform(get("/api/auth/invites/" + code)).andExpect(status().isNotFound());
        assertThat(read(mvc.perform(auth(get("/api/owner/invites"), owner)).andExpect(status().isOk()))).isEmpty();

        // İptal edilen kod çalışmaz
        JsonNode inv2 = read(mvc.perform(auth(post("/api/owner/invites"), owner).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isCreated()));
        mvc.perform(auth(delete("/api/owner/invites/" + inv2.get("id").asLong()), owner)).andExpect(status().isNoContent());
        mvc.perform(get("/api/auth/invites/" + inv2.get("code").asText())).andExpect(status().isNotFound());
        mvc.perform(post("/api/auth/join").contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"" + inv2.get("code").asText() + "\",\"fullName\":\"X Y\",\"email\":\"x@y.com\",\"password\":\"xy-sifre-12\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DirtiesContext(methodMode = DirtiesContext.MethodMode.AFTER_METHOD)
    void pendingRequestIsRemindedThenExpires() throws Exception {
        registerDevice(login("owner@demo.com"), "ExponentPushToken[owner-phone]").andExpect(status().isNoContent());
        JsonNode r = read(book(ahmetId, "2026-11-19T15:00:00", "Saç Kesimi", "05327770010").andExpect(status().isCreated()));
        String link = "/api/public/appointments/" + r.get("manageToken").asText();

        // 3 saat kala: henüz hatırlatma yok
        assertThat(requestJobs.remindPending(LocalDateTime.of(2026, 11, 19, 12, 0))).isZero();
        // 1 saat kala: bir kez hatırlatılır
        assertThat(requestJobs.remindPending(LocalDateTime.of(2026, 11, 19, 14, 0))).isPositive();
        assertThat(awaitPush("2026-11-19", "Yanıt bekleyen istek").tokens()).contains("ExponentPushToken[owner-phone]");
        assertThat(requestJobs.remindPending(LocalDateTime.of(2026, 11, 19, 14, 10))).isZero();

        // Saatinden önce düşmez
        requestJobs.expireOverdue(LocalDateTime.of(2026, 11, 19, 14, 59));
        mvc.perform(get(link)).andExpect(jsonPath("$.status").value("PENDING"));
        // Saati gelince düşer, müşteri nedenini görür
        assertThat(requestJobs.expireOverdue(LocalDateTime.of(2026, 11, 19, 15, 0))).isPositive();
        mvc.perform(get(link))
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.rejectReason").value(RequestJobs.EXPIRED_REASON));
    }

    // ------------------------------------------------------------------ şifre sıfırlama

    @Test
    @DirtiesContext(methodMode = DirtiesContext.MethodMode.AFTER_METHOD)
    void forgotPasswordResetsWithCodeAndEndsOldSessions() throws Exception {
        String oldSession = login("mehmet@demo.com");
        // Kayıtlı olmayan adres de aynı cevabı alır (hangi e-postaların kayıtlı olduğu anlaşılmasın)
        forgot("kimse@yok.com").andExpect(status().isNoContent());
        forgot("Mehmet@Demo.com").andExpect(status().isNoContent());
        String code = awaitCode("mehmet@demo.com", "şifre");
        assertThat(mails.sent.stream().noneMatch(m -> m.to().equals("kimse@yok.com"))).isTrue();

        // Token'lar saniye hassasiyetinde: eski oturumla sıfırlama aynı saniyeye denk gelmesin
        Thread.sleep(1100);
        reset("mehmet@demo.com", wrong(code), "yeni-sifre-123").andExpect(status().isBadRequest());
        reset("mehmet@demo.com", code, "kisa").andExpect(status().isBadRequest());
        reset("mehmet@demo.com", code, "yeni-sifre-123").andExpect(status().isNoContent());
        // Kod tek kullanımlık
        reset("mehmet@demo.com", code, "baska-sifre-123").andExpect(status().isBadRequest());

        // Eski şifre ve eski oturum geçersiz, yeni şifre çalışır
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"mehmet@demo.com\",\"password\":\"123456\"}")).andExpect(status().isUnauthorized());
        mvc.perform(auth(get("/api/panel/me"), oldSession)).andExpect(status().isUnauthorized());
        String fresh = login("mehmet@demo.com", "yeni-sifre-123");
        mvc.perform(auth(get("/api/panel/me"), fresh)).andExpect(status().isOk());
    }

    private org.springframework.test.web.servlet.ResultActions forgot(String email) throws Exception {
        return mvc.perform(post("/api/auth/forgot-password").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\"}"));
    }

    private org.springframework.test.web.servlet.ResultActions reset(String email, String code, String pw) throws Exception {
        return mvc.perform(post("/api/auth/reset-password").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"code\":\"" + code + "\",\"newPassword\":\"" + pw + "\"}"));
    }

    /** E-postalar arka planda gönderildiği için kısa süre bekler; içindeki 6 haneli kodu döner. */
    private String awaitCode(String to, String subjectText) throws InterruptedException {
        for (int i = 0; i < 50; i++) {
            for (MailMessage m : mails.sent) {
                if (m.to().equalsIgnoreCase(to) && m.subject().contains(subjectText)) {
                    mails.sent.remove(m);
                    java.util.regex.Matcher x = java.util.regex.Pattern.compile("\\b(\\d{6})\\b").matcher(m.body());
                    assertThat(x.find()).isTrue();
                    return x.group(1);
                }
            }
            Thread.sleep(100);
        }
        throw new AssertionError("E-posta gelmedi: " + to + " / " + subjectText);
    }

    private static String wrong(String code) {
        return code.equals("000000") ? "111111" : "000000";
    }

    // ------------------------------------------------------------------ link önizlemesi ve KVKK

    @Test
    void sharePreviewHasOpenGraphTags() throws Exception {
        String html = mvc.perform(get("/paylas/b/usta-berber"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(html).contains("<meta property=\"og:title\" content=\"Usta Berber · Online randevu\">");
        assertThat(html).contains("<meta property=\"og:url\" content=\"https://randevu.test/b/usta-berber\">");
        assertThat(html).contains("og:image\" content=\"https://images.unsplash.com/");
        assertThat(html).contains("12 yıllık tecrübe");
        mvc.perform(get("/paylas/b/olmayan")).andExpect(status().isNotFound());
    }

    @Test
    @DirtiesContext(methodMode = DirtiesContext.MethodMode.AFTER_METHOD)
    void oldCustomerDataIsAnonymized() throws Exception {
        book(ahmetId, "2026-11-20T10:00:00", "Saç Kesimi", "05327770020").andExpect(status().isCreated());
        String owner = login("owner@demo.com");
        // 24 ay dolmadan dokunulmaz
        assertThat(retentionJob.anonymize(LocalDateTime.of(2028, 11, 19, 0, 0))).isZero();
        assertThat(dayList(owner).toString()).contains("5327770020");
        // Süre dolunca ad, telefon ve not silinir; randevunun kendisi (tutar, tarih, hizmet) kalır
        assertThat(retentionJob.anonymize(LocalDateTime.of(2028, 11, 21, 0, 0))).isPositive();
        JsonNode after = dayList(owner);
        assertThat(after.toString()).doesNotContain("5327770020").contains(DataRetentionJob.ANONYMOUS);
        assertThat(after.get(0).get("totalPrice").decimalValue()).isPositive();
        JsonNode customers = read(mvc.perform(auth(get("/api/panel/customers").param("q", "7770020"), owner))
                .andExpect(status().isOk()));
        assertThat(customers).isEmpty();
    }

    private JsonNode dayList(String token) throws Exception {
        return read(mvc.perform(auth(get("/api/panel/appointments").param("from", "2026-11-20")
                .param("staffId", ahmetId.toString()), token)).andExpect(status().isOk()));
    }

    // ------------------------------------------------------------------ müşteriye SMS

    @Test
    @DirtiesContext(methodMode = DirtiesContext.MethodMode.AFTER_METHOD)
    void customerGetsSmsOnApprovalRejectionAndReminder() throws Exception {
        String owner = login("owner@demo.com");
        // Onay: müşteriye saat ve yönetim linki gider
        JsonNode r = read(book(ahmetId, "2026-11-24T10:00:00", "Saç Kesimi", "05327770030").andExpect(status().isCreated()));
        Long id = pendingId(owner, "2026-11-24", "5327770030");
        approve(owner, id, 60).andExpect(status().isOk());
        SmsMessage ok = awaitSms("5327770030", "APPROVED");
        assertThat(ok.text()).contains("Usta Berber: randevun onaylandı").contains("24 Kasım Salı 10:00")
                .contains("https://randevu.test/r/" + r.get("manageToken").asText());

        // Hatırlatma: 3 saat kala bir kez
        assertThat(requestJobs.remindCustomers(LocalDateTime.of(2026, 11, 24, 6, 0))).isZero();
        assertThat(requestJobs.remindCustomers(LocalDateTime.of(2026, 11, 24, 7, 30))).isEqualTo(1);
        assertThat(awaitSms("5327770030", "REMINDER").text()).startsWith("Hatırlatma: Usta Berber");
        assertThat(requestJobs.remindCustomers(LocalDateTime.of(2026, 11, 24, 8, 0))).isZero();

        // Ret: gerekçe ve işletme linki
        book(ahmetId, "2026-11-24T15:00:00", "Saç Kesimi", "05327770031").andExpect(status().isCreated());
        Long id2 = pendingId(owner, "2026-11-24", "5327770031");
        mvc.perform(auth(patch("/api/panel/appointments/" + id2 + "/reject"), owner)
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"O gün izinliyim\"}")).andExpect(status().isOk());
        assertThat(awaitSms("5327770031", "REJECTED").text()).contains("uygun değil").contains("O gün izinliyim")
                .contains("https://randevu.test/b/usta-berber");

        // Elle eklenen randevuda SMS yok (müşteri numarasını berbere verdi, sisteme değil)
        mvc.perform(auth(post("/api/panel/appointments"), owner).contentType(MediaType.APPLICATION_JSON)
                .content("{\"serviceIds\":[" + service.get("Saç Kesimi") + "],\"startTime\":\"2026-11-24T17:00:00\","
                        + "\"customerName\":\"Elle\",\"customerPhone\":\"05327770032\",\"durationMinutes\":30}"))
                .andExpect(status().isCreated());

        // Yönetici işletmenin SMS'ini kapatınca gitmez
        String admin = login("admin@test.com", "admin12345");
        JsonNode all = read(mvc.perform(auth(get("/api/admin/businesses"), admin)).andExpect(status().isOk()));
        Long bizId = null;
        for (JsonNode b : all) if (b.get("slug").asText().equals("usta-berber")) bizId = b.get("id").asLong();
        mvc.perform(auth(patch("/api/admin/businesses/" + bizId), admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"smsEnabled\":false}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.smsEnabled").value(false))
                .andExpect(jsonPath("$.appointmentsLast30Days").isNumber());
        book(ahmetId, "2026-11-25T10:00:00", "Saç Kesimi", "05327770033").andExpect(status().isCreated());
        approve(owner, pendingId(owner, "2026-11-25", "5327770033"), 30).andExpect(status().isOk());
        Thread.sleep(500);
        assertThat(smsBox.sent.stream().noneMatch(m -> m.phone().equals("5327770033") || m.phone().equals("5327770032"))).isTrue();
    }

    private Long pendingId(String token, String date, String phone) throws Exception {
        JsonNode list = read(mvc.perform(auth(get("/api/panel/appointments").param("from", date), token)).andExpect(status().isOk()));
        for (JsonNode a : list) if (phone.equals(a.get("customerPhone").asText())) return a.get("id").asLong();
        throw new AssertionError("Randevu bulunamadı: " + phone);
    }

    private SmsMessage awaitSms(String phone, String kind) throws InterruptedException {
        for (int i = 0; i < 50; i++) {
            for (SmsMessage m : smsBox.sent) {
                if (m.phone().equals(phone) && m.kind().equals(kind)) {
                    smsBox.sent.remove(m);
                    return m;
                }
            }
            Thread.sleep(100);
        }
        throw new AssertionError("SMS gelmedi: " + phone + " / " + kind);
    }

    private org.springframework.test.web.servlet.ResultActions registerDevice(String token, String device) throws Exception {
        return mvc.perform(auth(post("/api/panel/devices"), token).contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"" + device + "\",\"platform\":\"android\"}"));
    }

    /** Bildirimler arka planda gönderildiği için kısa süre bekler. */
    private PushMessage awaitPush(String date, String text) throws InterruptedException {
        for (int i = 0; i < 50; i++) {
            for (PushMessage m : pushes.sent) {
                if (date.equals(m.data().get("date")) && (m.title().contains(text) || m.body().contains(text))) {
                    pushes.sent.remove(m);
                    return m;
                }
            }
            Thread.sleep(100);
        }
        throw new AssertionError("Bildirim gelmedi: " + date + " / " + text);
    }

    private org.springframework.test.web.servlet.ResultActions book(Long staffId, String start, String serviceName, String phone)
            throws Exception {
        String staff = staffId == null ? "" : "\"staffId\":" + staffId + ",";
        String body = "{" + staff + "\"serviceIds\":[" + service.get(serviceName) + "],\"startTime\":\"" + start
                + "\",\"customerName\":\"Test Müşteri\",\"customerPhone\":\"" + phone + "\"}";
        return mvc.perform(post("/api/public/businesses/usta-berber/appointments")
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private org.springframework.test.web.servlet.ResultActions panelManual(String token, Long staffId, String start,
                                                                          String name, String phone) throws Exception {
        String staff = staffId == null ? "" : "\"staffId\":" + staffId + ",";
        String ph = phone == null ? "" : ",\"customerPhone\":\"" + phone + "\"";
        String body = "{" + staff + "\"serviceIds\":[" + service.get("Saç Kesimi") + "],\"startTime\":\"" + start
                + "\",\"durationMinutes\":30,\"customerName\":\"" + name + "\"" + ph + "}";
        return mvc.perform(auth(post("/api/panel/appointments"), token).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    // ------------------------------------------------------------------ jeton yenileme

    /**
     * Yenileme jetonu: erişim jetonu süresi dolduğunda oturumu kurtarır, ama kendisi
     * korumalı uçlarda erişim jetonu yerine KULLANILAMAZ (typ denetimi).
     */
    @Test
    void refreshTokenRenewsAccessAndCannotBeUsedAsAccessToken() throws Exception {
        JsonNode auth = read(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"owner@demo.com\",\"password\":\"123456\"}"))
                .andExpect(status().isOk()));

        String access = auth.get("accessToken").asText();
        String refresh = auth.get("refreshToken").asText();
        assertThat(access).isNotBlank();
        assertThat(refresh).isNotBlank();
        assertThat(auth.get("refreshExpiresInMs").asLong()).isGreaterThan(auth.get("expiresInMs").asLong());

        // Erişim jetonu korumalı uçta çalışır
        mvc.perform(auth(get("/api/owner/business"), access)).andExpect(status().isOk());

        // Yenileme jetonu korumalı uçta ÇALIŞMAZ
        mvc.perform(auth(get("/api/owner/business"), refresh)).andExpect(status().isUnauthorized());

        // Yenileme ucu yeni bir çift verir
        JsonNode renewed = read(mvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + refresh + "\"}"))
                .andExpect(status().isOk()));
        String newAccess = renewed.get("accessToken").asText();
        assertThat(newAccess).isNotBlank();
        assertThat(renewed.get("refreshToken").asText()).isNotBlank();
        mvc.perform(auth(get("/api/owner/business"), newAccess)).andExpect(status().isOk());

        // Bozuk jeton reddedilir
        mvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"bozuk.jeton.degeri\"}"))
                .andExpect(status().isBadRequest());
    }

    private String login(String email) throws Exception {
        return login(email, "123456");
    }

    private String login(String email, String password) throws Exception {
        JsonNode r = read(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk()));
        return r.get("accessToken").asText();
    }

    private static MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder b, String token) {
        return b.header("Authorization", "Bearer " + token);
    }

    private JsonNode read(org.springframework.test.web.servlet.ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
    }
}
