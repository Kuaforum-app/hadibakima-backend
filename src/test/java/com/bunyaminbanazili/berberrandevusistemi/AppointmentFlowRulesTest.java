package com.bunyaminbanazili.berberrandevusistemi;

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

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Randevu durum geçişleri ve çakışma kuralları uçtan uca entegrasyon testleri.
 * EmailVerificationOffTest yapısını takip eder.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties",
        properties = {
                "app.email-verification-required=false",
                "app.max-active-bookings-per-phone=3",
                "app.booking-window-days=60",
                "app.cancel-min-hours=2"
        })
class AppointmentFlowRulesTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    String ownerToken;
    String businessSlug;
    Long ownerStaffId;
    Long serviceId;
    LocalDate futureDate;
    LocalDateTime slot10_00;
    LocalDateTime slot10_30;
    LocalDateTime slot11_00;
    int phoneCounter = 0;

    @BeforeEach
    void setup() throws Exception {
        // 1) İşletme kaydı (benzersiz e-posta)
        String email = "owner" + System.nanoTime() + "@test.com";
        String regBody = """
                {
                  "businessName": "Test Berber",
                  "fullName": "Ahmet Usta",
                  "email": "%s",
                  "password": "guclu-sifre-1x7",
                  "phoneNumber": "05391112233"
                }
                """.formatted(email);
        JsonNode reg = json.readTree(mvc.perform(post("/api/auth/register-business")
                        .contentType(MediaType.APPLICATION_JSON).content(regBody))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        ownerToken = reg.get("accessToken").asText();
        businessSlug = reg.get("businessSlug").asText();
        ownerStaffId = reg.get("staffId").asLong();

        // 2) Hizmet oluştur (POST /api/owner/services)
        String svcBody = """
                {
                  "name": "Saç Kesimi",
                  "description": "Test hizmeti",
                  "price": 300.00,
                  "durationMinutes": 30,
                  "sortOrder": 0
                }
                """;
        JsonNode svc = json.readTree(mvc.perform(post("/api/owner/services")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON).content(svcBody))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        serviceId = svc.get("id").asLong();

        // 3) Gelecek tarih ve saatler (mesai 09:00-19:00 içinde)
        // Yeni işletme pazar kapalı: hedef gün pazara denk gelirse pazartesiye kaydır (test haftanın gününe bağlı kalmasın)
        futureDate = (LocalDate.now().plusDays(2).getDayOfWeek() == java.time.DayOfWeek.SUNDAY ? LocalDate.now().plusDays(3) : LocalDate.now().plusDays(2));
        slot10_00 = futureDate.atTime(10, 0);
        slot10_30 = futureDate.atTime(10, 30);
        slot11_00 = futureDate.atTime(11, 0);
    }

    // ---------- Yardımcı metotlar ----------

    private String authHeader() {
        return "Bearer " + ownerToken;
    }

    /**
     * Başlamış (10 dk önce) ama 30 dakikalık süresi gece yarısını aşmayan bir başlangıç. Gece yarısı
     * civarında çalışan testte randevu iki güne taşınca durum geri alma 409 veriyordu.
     */
    private static LocalDateTime startedTodayForThirtyMinutes() {
        LocalDateTime now = LocalDateTime.now().withSecond(0).withNano(0);
        LocalDateTime started = now.minusMinutes(10);
        if (!started.toLocalDate().equals(now.toLocalDate())) return now.toLocalDate().atStartOfDay();
        if (started.plusMinutes(30).isAfter(now.toLocalDate().atTime(23, 59))) return now.toLocalDate().atTime(23, 29);
        return started;
    }

    private String createManualAppointment(LocalDateTime start, Integer duration, String customerName, String phone) throws Exception {
        String body = """
                {
                  "staffId": null,
                  "serviceIds": [%d],
                  "startTime": "%s",
                  "customerName": "%s",
                  "customerPhone": "%s",
                  "note": null,
                  "durationMinutes": %d,
                  "totalPrice": null
                }
                """.formatted(serviceId, start, customerName, phone, duration);
        String resp = mvc.perform(post("/api/panel/appointments")
                        .header("Authorization", authHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return json.readTree(resp).get("id").asText();
    }

    private JsonNode createPublicAppointment(LocalDateTime start, Long staffId, String customerName, String phone) throws Exception {
        String staffPart = staffId != null ? "\"staffId\": " + staffId + "," : "\"staffId\": null,";
        String body = """
                {
                  %s
                  "serviceIds": [%d],
                  "startTime": "%s",
                  "customerName": "%s",
                  "customerPhone": "%s",
                  "note": "Test notu"
                }
                """.formatted(staffPart, serviceId, start, customerName, phone);
        String resp = mvc.perform(post("/api/public/businesses/" + businessSlug + "/appointments")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return json.readTree(resp);
    }

    private JsonNode approveAppointment(Long appointmentId, Integer duration, LocalDateTime startTime, Long staffId) throws Exception {
        String startPart = startTime != null ? "\"startTime\": \"" + startTime + "\"," : "";
        String staffPart = staffId != null ? "\"staffId\": " + staffId + "," : "";
        String body = """
                {
                  "durationMinutes": %d,
                  %s
                  %s
                  "totalPrice": null
                }
                """.formatted(duration, startPart, staffPart);
        String resp = mvc.perform(patch("/api/panel/appointments/" + appointmentId + "/approve")
                        .header("Authorization", authHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andReturn().getResponse().getContentAsString();
        return json.readTree(resp);
    }

    private JsonNode rejectAppointment(Long appointmentId, String reason) throws Exception {
        String body = reason != null ? "{\"reason\": \"" + reason + "\"}" : "{}";
        String resp = mvc.perform(patch("/api/panel/appointments/" + appointmentId + "/reject")
                        .header("Authorization", authHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andReturn().getResponse().getContentAsString();
        return json.readTree(resp);
    }

    private JsonNode updateStatus(Long appointmentId, String status) throws Exception {
        String body = "{\"status\": \"" + status + "\"}";
        String resp = mvc.perform(patch("/api/panel/appointments/" + appointmentId + "/status")
                        .header("Authorization", authHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andReturn().getResponse().getContentAsString();
        return json.readTree(resp);
    }

    private JsonNode rescheduleAppointment(Long appointmentId, LocalDateTime newStart, Long staffId) throws Exception {
        String staffPart = staffId != null ? ",\"staffId\": " + staffId : "";
        String body = """
                {
                  "startTime": "%s"%s
                }
                """.formatted(newStart, staffPart);
        String resp = mvc.perform(patch("/api/panel/appointments/" + appointmentId + "/reschedule")
                        .header("Authorization", authHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andReturn().getResponse().getContentAsString();
        return json.readTree(resp);
    }

    private JsonNode getPanelAppointments() throws Exception {
        return getPanelAppointments(futureDate);
    }

    private JsonNode getPanelAppointments(LocalDate day) throws Exception {
        String resp = mvc.perform(get("/api/panel/appointments")
                        .header("Authorization", authHeader())
                        .param("from", day.toString())
                        .param("to", day.toString()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(resp);
    }

    private Long findAppointmentIdByCustomerName(String customerName) throws Exception {
        JsonNode list = getPanelAppointments();
        for (JsonNode a : list) {
            if (customerName.equals(a.get("customerName").asText())) {
                return a.get("id").asLong();
            }
        }
        throw new IllegalStateException("Randevu bulunamadı: " + customerName);
    }

    private String nextPhone() {
        return "0532" + String.format("%07d", ++phoneCounter);
    }

    @Test
    void elleRandevu_adYazilmadan_eklenir_ve_Musteri_yazilir() throws Exception {
        String body = """
                { "serviceIds": [%d], "startTime": "%s", "durationMinutes": 30 }
                """.formatted(serviceId, slot10_00);
        String resp = mvc.perform(post("/api/panel/appointments")
                        .header("Authorization", authHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        org.assertj.core.api.Assertions.assertThat(json.readTree(resp).get("customerName").asText()).isEqualTo("Müşteri");
    }

    @Test
    void timeBlockInThePastIsRejected_butOngoingBlockIsAllowed() throws Exception {
        // M10: tamamen geçmişte kalan aralık kapatılamaz
        LocalDateTime pastStart = LocalDateTime.now().minusHours(3).withSecond(0).withNano(0);
        mvc.perform(post("/api/panel/blocks")
                        .header("Authorization", authHeader())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"staffId\":null,\"startTime\":\"" + pastStart + "\",\"endTime\":\""
                                + pastStart.plusHours(1) + "\",\"reason\":\"Gecmis\"}"))
                .andExpect(status().isBadRequest());

        // Şu an süren mola (başlangıç geçmişte, bitiş gelecekte) kapatılabilir
        LocalDateTime ongoing = LocalDateTime.now().minusMinutes(5).withSecond(0).withNano(0);
        mvc.perform(post("/api/panel/blocks")
                        .header("Authorization", authHeader())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"staffId\":null,\"startTime\":\"" + ongoing + "\",\"endTime\":\""
                                + ongoing.plusMinutes(30) + "\",\"reason\":\"Mola\",\"force\":true}"))
                .andExpect(status().isCreated());
    }

    @Test
    void timeBlockCanBeExtendedInOneStep() throws Exception {
        LocalDate day = LocalDate.now().plusDays(3);
        if (day.getDayOfWeek() == java.time.DayOfWeek.SUNDAY) day = day.plusDays(1); // kapalı gün
        LocalDateTime start = day.atTime(12, 0);

        // Blok aç: 12:00-12:30
        String created = mvc.perform(post("/api/panel/blocks")
                        .header("Authorization", authHeader())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"staffId\":null,\"startTime\":\"" + start + "\",\"endTime\":\""
                                + start.plusMinutes(30) + "\",\"reason\":\"Mola\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long id = json.readTree(created).get("id").asLong();

        // Yalnız bitişi uzat: 12:00-13:00; başlangıç ve açıklama aynı kalır
        String patched = mvc.perform(patch("/api/panel/blocks/" + id)
                        .header("Authorization", authHeader())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"endTime\":\"" + start.plusHours(1) + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        JsonNode b = json.readTree(patched);
        assertThat(b.get("id").asLong()).isEqualTo(id);
        assertThat(b.get("startTime").asText()).startsWith(start.toString());
        assertThat(b.get("endTime").asText()).startsWith(start.plusHours(1).toString());
        assertThat(b.get("reason").asText()).isEqualTo("Mola");

        // 13:30'da onaylı randevu var: blok oraya uzatılamaz, "yine de kapat" ile uzatılır
        createManualAppointment(start.plusMinutes(90), 30, "Musteri Uzat", nextPhone());
        mvc.perform(patch("/api/panel/blocks/" + id)
                        .header("Authorization", authHeader())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"endTime\":\"" + start.plusHours(2) + "\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(patch("/api/panel/blocks/" + id)
                        .header("Authorization", authHeader())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"endTime\":\"" + start.plusHours(2) + "\",\"force\":true}"))
                .andExpect(status().isOk());

        // Geçmişe çekilemez, bitiş başlangıçtan önce olamaz, olmayan blok 404
        LocalDateTime past = LocalDateTime.now().minusDays(2).withSecond(0).withNano(0);
        mvc.perform(patch("/api/panel/blocks/" + id)
                        .header("Authorization", authHeader())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"startTime\":\"" + past + "\",\"endTime\":\"" + past.plusHours(1) + "\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(patch("/api/panel/blocks/" + id)
                        .header("Authorization", authHeader())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"endTime\":\"" + start.minusMinutes(30) + "\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(patch("/api/panel/blocks/999999")
                        .header("Authorization", authHeader())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"endTime\":\"" + start.plusHours(1) + "\"}"))
                .andExpect(status().isNotFound());
    }

    private void createTimeBlock(LocalDateTime start, LocalDateTime end) throws Exception {
        String body = """
                {
                  "staffId": null,
                  "startTime": "%s",
                  "endTime": "%s",
                  "reason": "Mola"
                }
                """.formatted(start, end);
        mvc.perform(post("/api/panel/blocks")
                        .header("Authorization", authHeader())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
    }

    private JsonNode getPublicAppointment(String token) throws Exception {
        String resp = mvc.perform(get("/api/public/appointments/" + token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(resp);
    }

    private JsonNode cancelPublicAppointment(String token) throws Exception {
        String resp = mvc.perform(post("/api/public/appointments/" + token + "/cancel"))
                .andReturn().getResponse().getContentAsString();
        return json.readTree(resp);
    }

    // ---------- TESTLER ----------

    @Test
    void confirmed_ile_completed_noShow_canceled_gecislerine_izin_verir() throws Exception {
        // "Tamamlandı/gelmedi" yalnız saati gelmiş randevuya verilir (M6): 10 dk önce başlamış, sürmekte olan randevu.
        // Geri alma (→ CONFIRMED) çalışma penceresine bakar: test her saatte çalışsın diye işletme tüm gün açık.
        // (Gece yarısının ±20 dakikasında randevu iki güne taştığı için geri alma 409 verebilir.)
        mvc.perform(put("/api/owner/business").header("Authorization", authHeader())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"workStartTime\":\"00:00:00\",\"workEndTime\":\"23:59:00\",\"closedDays\":[]}"))
                .andExpect(status().isOk());
        LocalDateTime started = startedTodayForThirtyMinutes();
        String apptIdStr = createManualAppointment(started, 30, "Müşteri A", nextPhone());
        Long apptId = Long.valueOf(apptIdStr);

        // CONFIRMED -> COMPLETED
        JsonNode r1 = updateStatus(apptId, "COMPLETED");
        assertThat(r1.get("status").asText()).isEqualTo("COMPLETED");
        assertThat(r1.get("id").asLong()).isEqualTo(apptId);

        // COMPLETED -> NO_SHOW
        JsonNode r2 = updateStatus(apptId, "NO_SHOW");
        assertThat(r2.get("status").asText()).isEqualTo("NO_SHOW");

        // NO_SHOW -> CONFIRMED (düzeltme)
        JsonNode r3 = updateStatus(apptId, "CONFIRMED");
        assertThat(r3.get("status").asText()).isEqualTo("CONFIRMED");

        // CONFIRMED -> CANCELED
        JsonNode r4 = updateStatus(apptId, "CANCELED");
        assertThat(r4.get("status").asText()).isEqualTo("CANCELED");
    }

    @Test
    void canceled_ile_rejected_durumlarindan_cikis_yasak() throws Exception {
        String apptIdStr = createManualAppointment(slot10_00, 30, "Müşteri B", nextPhone());
        Long apptId = Long.valueOf(apptIdStr);

        // CONFIRMED -> CANCELED
        updateStatus(apptId, "CANCELED");

        // CANCELED -> CONFIRMED reddedilir (400)
        mvc.perform(patch("/api/panel/appointments/" + apptId + "/status")
                        .header("Authorization", authHeader())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\": \"CONFIRMED\"}"))
                .andExpect(status().isBadRequest());

        // REJECTED randevu oluştur (müşteri isteği -> reddet)
        JsonNode pub = createPublicAppointment(slot10_30, ownerStaffId, "Müşteri C", nextPhone());
        Long pendingId = findAppointmentIdByCustomerName("Müşteri C");
        rejectAppointment(pendingId, "Uygun değil");

        // REJECTED -> herhangi bir durum reddedilir (400)
        mvc.perform(patch("/api/panel/appointments/" + pendingId + "/status")
                        .header("Authorization", authHeader())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\": \"CONFIRMED\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(patch("/api/panel/appointments/" + pendingId + "/status")
                        .header("Authorization", authHeader())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\": \"CANCELED\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void pending_durumunda_status_ucluyla_confirmed_yapilamaz_sadece_approve_ile() throws Exception {
        JsonNode pub = createPublicAppointment(slot10_00, ownerStaffId, "Müşteri D", nextPhone());
        Long pendingId = findAppointmentIdByCustomerName("Müşteri D");

        // PENDING -> CONFIRMED status uçuyla denenirse 400
        mvc.perform(patch("/api/panel/appointments/" + pendingId + "/status")
                        .header("Authorization", authHeader())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\": \"CONFIRMED\"}"))
                .andExpect(status().isBadRequest());

        // Doğru yol: approve ile onayla
        JsonNode approved = approveAppointment(pendingId, 30, null, ownerStaffId);
        assertThat(approved.get("status").asText()).isEqualTo("CONFIRMED");
    }

    @Test
    void approve_sure_30_kati_degilse_400_cakisma_olursa_409() throws Exception {
        JsonNode pub = createPublicAppointment(slot10_00, ownerStaffId, "Müşteri E", nextPhone());
        Long pendingId = findAppointmentIdByCustomerName("Müşteri E");

        // Süre 30'un katı değil (20 dk) -> 400
        mvc.perform(patch("/api/panel/appointments/" + pendingId + "/approve")
                        .header("Authorization", authHeader())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"durationMinutes\": 20}"))
                .andExpect(status().isBadRequest());

        // Aynı berberde onaylı randevu varsa approve -> 409
        // Önce elle onaylı randevu oluştur
        createManualAppointment(slot10_00, 30, "Başka Müşteri", nextPhone());
        // Sonra approve dene -> 409
        mvc.perform(patch("/api/panel/appointments/" + pendingId + "/approve")
                        .header("Authorization", authHeader())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"durationMinutes\": 30}"))
                .andExpect(status().isConflict());
    }

    @Test
    void ayni_berbere_ayni_saat_elle_randevu_409() throws Exception {
        createManualAppointment(slot10_00, 30, "İlk Müşteri", nextPhone());

        // Aynı saate ikinci elle randevu -> 409
        mvc.perform(post("/api/panel/appointments")
                        .header("Authorization", authHeader())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {
                                  "staffId": null,
                                  "serviceIds": [%d],
                                  "startTime": "%s",
                                  "customerName": "İkinci Müşteri",
                                  "customerPhone": "%s",
                                  "note": null,
                                  "durationMinutes": 30,
                                  "totalPrice": null
                                }
                                """.formatted(serviceId, slot10_00, nextPhone())))
                .andExpect(status().isConflict());
    }

    @Test
    void reschedule_dolu_saate_409_bos_saate_200_ve_yeni_saat_donur() throws Exception {
        String apptIdStr = createManualAppointment(slot10_00, 30, "Müşteri F", nextPhone());
        Long apptId = Long.valueOf(apptIdStr);

        // Başka bir onaylı randevu oluştur (11:00)
        createManualAppointment(slot11_00, 30, "Başka Müşteri 2", nextPhone());

        // 11:00'a taşı -> 409
        mvc.perform(patch("/api/panel/appointments/" + apptId + "/reschedule")
                        .header("Authorization", authHeader())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"startTime\": \"" + slot11_00 + "\" }"))
                .andExpect(status().isConflict());

        // Boş saate taşı (10:30) -> 200. Müşterinin telefonu kayıtlı ve randevu onaylı: saat hemen
        // değişmez, müşteriye öneri olarak gider (V14). Randevu müşteri kabul edene kadar 10:00'da kalır.
        JsonNode moved = rescheduleAppointment(apptId, slot10_30, null);
        assertThat(moved.get("startTime").asText()).contains("10:00:00");
        assertThat(moved.get("proposedStartTime").asText()).contains("10:30:00");
        assertThat(moved.get("proposedEndTime").asText()).contains("11:00:00");
    }

    @Test
    void saat_kapatma_araligi_elle_randevu_reddedilir_force_yoksa() throws Exception {
        // 10:00-11:00 arası kapat
        createTimeBlock(slot10_00, slot11_00);

        // Elle randevu dene -> 409
        mvc.perform(post("/api/panel/appointments")
                        .header("Authorization", authHeader())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {
                                  "staffId": null,
                                  "serviceIds": [%d],
                                  "startTime": "%s",
                                  "customerName": "Müşteri G",
                                  "customerPhone": "%s",
                                  "note": null,
                                  "durationMinutes": 30,
                                  "totalPrice": null
                                }
                                """.formatted(serviceId, slot10_00, nextPhone())))
                .andExpect(status().isConflict());
    }

    @Test
    void musteri_linkiyle_iptal_pending_istekte_calisir_ikinci_iptal_400() throws Exception {
        JsonNode pub = createPublicAppointment(slot10_00, ownerStaffId, "Müşteri H", nextPhone());
        String token = pub.get("manageToken").asText();

        // İlk iptal -> 200, status CANCELED
        JsonNode c1 = cancelPublicAppointment(token);
        assertThat(c1.get("status").asText()).isEqualTo("CANCELED");
        assertThat(c1.get("cancellable").asBoolean()).isFalse();

        // İkinci iptal -> 400
        mvc.perform(post("/api/public/appointments/" + token + "/cancel"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void completed_den_confirmed_geri_alma_arada_baska_onayli_varsa_409() throws Exception {
        // 1) Saati gelmiş (10 dk önce başlamış) randevu -> COMPLETED (M6: gelecekteki randevu tamamlanamaz).
        // İşletme tüm gün açık: geri alma kontrolü çalışma penceresine bakar, test her saatte aynı sonucu versin.
        mvc.perform(put("/api/owner/business").header("Authorization", authHeader())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"workStartTime\":\"00:00:00\",\"workEndTime\":\"23:59:00\",\"closedDays\":[]}"))
                .andExpect(status().isOk());
        LocalDateTime started = startedTodayForThirtyMinutes();
        String apptIdStr = createManualAppointment(started, 30, "Müşteri I", nextPhone());
        Long apptId = Long.valueOf(apptIdStr);
        assertThat(updateStatus(apptId, "COMPLETED").get("status").asText()).isEqualTo("COMPLETED");

        // 2) COMPLETED da saati kapattığı için araya randevu konamaz; arada saat "yine de kapat" ile kapatılmış olsun
        mvc.perform(post("/api/panel/blocks")
                        .header("Authorization", authHeader())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"staffId\":null,\"startTime\":\"" + started + "\",\"endTime\":\"" + started.plusMinutes(30)
                                + "\",\"reason\":\"Kapalı\",\"force\":true}"))
                .andExpect(status().isCreated());

        // 3) COMPLETED -> CONFIRMED geri alma dene -> 409
        mvc.perform(patch("/api/panel/appointments/" + apptId + "/status")
                        .header("Authorization", authHeader())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\": \"CONFIRMED\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void reject_gerekceli_musteri_linkinde_rejected_ve_gerekce_gosterir() throws Exception {
        JsonNode pub = createPublicAppointment(slot10_00, ownerStaffId, "Müşteri J", nextPhone());
        String token = pub.get("manageToken").asText();
        Long pendingId = findAppointmentIdByCustomerName("Müşteri J");

        // Reddet
        rejectAppointment(pendingId, "O saatte doluyum, 14:00 uygun");

        // Müşteri linkini kontrol et
        JsonNode detail = getPublicAppointment(token);
        assertThat(detail.get("status").asText()).isEqualTo("REJECTED");
        assertThat(detail.get("rejectReason").asText()).isEqualTo("O saatte doluyum, 14:00 uygun");
        assertThat(detail.get("staffAssigned").asBoolean()).isTrue();
        // Harita kartı alanları her zaman döner; bu test işletmesinde konum girilmediği için null
        assertThat(detail.has("businessLatitude")).isTrue();
        assertThat(detail.get("businessLatitude").isNull()).isTrue();
        assertThat(detail.get("businessLongitude").isNull()).isTrue();
    }

    @Test
    void fark_etmez_istegi_sahip_onaylarken_staffId_zorunlu() throws Exception {
        // staffId=null (fark etmez) ile müşteri isteği
        JsonNode pub = createPublicAppointment(slot10_00, null, "Müşteri K", nextPhone());
        String token = pub.get("manageToken").asText();
        Long pendingId = findAppointmentIdByCustomerName("Müşteri K");

        // staffAssigned false olmalı
        JsonNode detail = getPublicAppointment(token);
        assertThat(detail.get("staffAssigned").asBoolean()).isFalse();
        assertThat(detail.path("staffName").isNull() || detail.path("staffName").isMissingNode()).isTrue();

        // Onaylarken staffId vermeden dene -> 400
        mvc.perform(patch("/api/panel/appointments/" + pendingId + "/approve")
                        .header("Authorization", authHeader())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"durationMinutes\": 30}"))
                .andExpect(status().isBadRequest());

        // staffId vererek onayla -> 200
        JsonNode approved = approveAppointment(pendingId, 30, null, ownerStaffId);
        assertThat(approved.get("status").asText()).isEqualTo("CONFIRMED");
        assertThat(approved.get("staffAssigned").asBoolean()).isTrue();
    }

    @Test
    void fark_etmez_istegi_tasirken_staffId_zorunlu() throws Exception {
        // staffId=null (fark etmez) ile müşteri isteği
        JsonNode pub = createPublicAppointment(slot10_00, null, "Müşteri T", nextPhone());
        String token = pub.get("manageToken").asText();
        Long pendingId = findAppointmentIdByCustomerName("Müşteri T");

        // staffAssigned false olmalı
        JsonNode detail = getPublicAppointment(token);
        assertThat(detail.get("staffAssigned").asBoolean()).isFalse();

        // Taşırken staffId vermeden dene -> 400
        mvc.perform(patch("/api/panel/appointments/" + pendingId + "/reschedule")
                        .header("Authorization", authHeader())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"startTime\": \"" + slot10_30 + "\" }"))
                .andExpect(status().isBadRequest());

        // staffId vererek taşı -> 200
        JsonNode moved = rescheduleAppointment(pendingId, slot10_30, ownerStaffId);
        assertThat(moved.get("status").asText()).isEqualTo("PENDING");
        assertThat(moved.get("staffAssigned").asBoolean()).isTrue();
        assertThat(moved.get("startTime").asText()).contains("10:30:00");
    }

    @Test
    void ayni_telefonla_maks_3_aktif_istek_409() throws Exception {
        String phone = nextPhone(); // aynı telefonu kullan

        // 3 adet PENDING/ONAYLI randevu oluştur
        createPublicAppointment(slot10_00, ownerStaffId, "Müşteri L1", phone);
        createPublicAppointment(slot10_30, ownerStaffId, "Müşteri L2", phone);
        createPublicAppointment(slot11_00, ownerStaffId, "Müşteri L3", phone);

        // 4. istek -> 409
        mvc.perform(post("/api/public/businesses/" + businessSlug + "/appointments")
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {
                                  "staffId": %d,
                                  "serviceIds": [%d],
                                  "startTime": "%s",
                                  "customerName": "Müşteri L4",
                                  "customerPhone": "%s",
                                  "note": "Test"
                                }
                                """.formatted(ownerStaffId, serviceId, futureDate.atTime(11, 30), phone)))
                .andExpect(status().isConflict());
    }

    @Test
    void gecmis_saate_elle_randevu_olusturulursa_direct_completed() throws Exception {
        LocalDateTime past = LocalDateTime.now().minusHours(2);
        String apptIdStr = createManualAppointment(past, 30, "Geçmiş Müşteri", nextPhone());
        Long apptId = Long.valueOf(apptIdStr);

        // Panelden (randevunun kendi gününden) çek ve status COMPLETED olmalı
        JsonNode list = getPanelAppointments(past.toLocalDate());
        boolean found = false;
        for (JsonNode a : list) {
            if (a.get("id").asLong() == apptId) {
                assertThat(a.get("status").asText()).isEqualTo("COMPLETED");
                found = true;
                break;
            }
        }
        assertThat(found).isTrue();
    }
}
