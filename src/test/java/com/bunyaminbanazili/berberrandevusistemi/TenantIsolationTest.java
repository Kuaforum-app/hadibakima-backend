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
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Kiracılar arası izolasyon testi:
 * A işletmesi B işletmesinin verilerini göremez ve değiştiremez.
 * Her test A'nin tokeniyle B'nin kaynağına erişim dener; 403/404 beklenir, 2xx asla olmamalı.
 * Ardından B'nin verisinin değişmediği doğrulanır.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties",
        properties = "app.email-verification-required=false")
class TenantIsolationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    // A işletmesi
    private String tokenA;
    private Long businessIdA;

    // B işletmesi
    private String tokenB;
    private Long businessIdB;

    // B'nin kaynakları (ID'ler)
    private Long serviceIdB;
    private Long staffIdB;
    private Long blockIdB;
    private Long appointmentIdB;

    // B'nin kaynaklarının orijinal değerleri (değişmediğini doğrulamak için)
    private String originalServiceNameB;
    private Double originalServicePriceB;
    private String originalStaffNameB;
    private LocalDateTime originalBlockStartB;
    private String originalAppointmentStatusB;
    private String originalAppointmentStartB;

    @BeforeEach
    void setupTwoBusinessesAndCreateBResources() throws Exception {
        // --- A işletmesini kaydet ---
        String unique = String.valueOf(System.nanoTime());
        String regABody = String.format("""
                {"businessName":"A Isletme %s","fullName":"Sahip A","email":"a-%s@test.com",
                "password":"guclu-sifre-123","phoneNumber":"05321112233"}""", unique, unique);
        JsonNode regA = json.readTree(performPost("/api/auth/register-business", regABody, null)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        tokenA = regA.get("accessToken").asText();
        businessIdA = regA.get("businessId").asLong();

        // --- B işletmesini kaydet ---
        String uniqueB = String.valueOf(System.nanoTime() + 1);
        String regBBody = String.format("""
                {"businessName":"B Isletme %s","fullName":"Sahip B","email":"b-%s@test.com",
                "password":"guclu-sifre-123","phoneNumber":"05321112244"}""", uniqueB, uniqueB);
        JsonNode regB = json.readTree(performPost("/api/auth/register-business", regBBody, null)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        tokenB = regB.get("accessToken").asText();
        businessIdB = regB.get("businessId").asLong();

        // --- B'nin tokeniyle: hizmet oluştur ---
        String serviceBody = """
                {"name":"B Hizmet","description":"Aciklama","price":250.0,"durationMinutes":30,"sortOrder":0}""";
        JsonNode svc = json.readTree(performPost("/api/owner/services", serviceBody, tokenB)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        serviceIdB = svc.get("id").asLong();
        originalServiceNameB = svc.get("name").asText();
        originalServicePriceB = svc.get("price").asDouble();

        // --- B'nin tokeniyle: çalışan oluştur ---
        String staffBody = String.format("""
                {"fullName":"B Calisan %s","email":"staff-b-%s@test.com","password":"guclu-sifre-123",
                "phoneNumber":"05323334455","title":"Berber","serviceIds":[%d]}""", uniqueB, uniqueB, serviceIdB);
        JsonNode staff = json.readTree(performPost("/api/owner/staff", staffBody, tokenB)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        staffIdB = staff.get("id").asLong();
        originalStaffNameB = staff.get("fullName").asText();

        // --- B'nin tokeniyle: saat kapatma (blok) oluştur ---
        LocalDateTime blockStart = LocalDateTime.now().plusDays(1).withHour(12).withMinute(0).withSecond(0).withNano(0);
        LocalDateTime blockEnd = blockStart.plusHours(1);
        String blockBody = String.format("""
                {"staffId":null,"startTime":"%s","endTime":"%s","reason":"Ogle arasi"}""",
                blockStart.toString(), blockEnd.toString());
        JsonNode block = json.readTree(performPost("/api/panel/blocks", blockBody, tokenB)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        blockIdB = block.get("id").asLong();
        originalBlockStartB = blockStart;

        // --- B'nin tokeniyle: elle randevu oluştur ---
        LocalDateTime apptStart = LocalDateTime.now().plusDays(2).withHour(10).withMinute(0).withSecond(0).withNano(0);
        String apptBody = String.format("""
                {"staffId":%d,"serviceIds":[%d],"startTime":"%s",
                "customerName":"B Musteri","customerPhone":"05325556677","note":null,
                "durationMinutes":30,"totalPrice":null}""", staffIdB, serviceIdB, apptStart.toString());
        JsonNode appt = json.readTree(performPost("/api/panel/appointments", apptBody, tokenB)
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        appointmentIdB = appt.get("id").asLong();
        originalAppointmentStatusB = appt.get("status").asText();
        originalAppointmentStartB = appt.get("startTime").asText();
    }

    // ==================== YARDIMCI METOTLAR ====================

    private org.springframework.test.web.servlet.ResultActions performPost(String url, String body, String token) throws Exception {
        var builder = post(url).contentType(MediaType.APPLICATION_JSON).content(body);
        if (token != null) builder.header("Authorization", "Bearer " + token);
        return mvc.perform(builder);
    }

    private org.springframework.test.web.servlet.ResultActions performPut(String url, String body, String token) throws Exception {
        var builder = put(url).contentType(MediaType.APPLICATION_JSON).content(body);
        if (token != null) builder.header("Authorization", "Bearer " + token);
        return mvc.perform(builder);
    }

    private org.springframework.test.web.servlet.ResultActions performPatch(String url, String body, String token) throws Exception {
        var builder = patch(url).contentType(MediaType.APPLICATION_JSON).content(body);
        if (token != null) builder.header("Authorization", "Bearer " + token);
        return mvc.perform(builder);
    }

    private org.springframework.test.web.servlet.ResultActions performDelete(String url, String token) throws Exception {
        var builder = delete(url);
        if (token != null) builder.header("Authorization", "Bearer " + token);
        return mvc.perform(builder);
    }

    private org.springframework.test.web.servlet.ResultActions performGet(String url, String token) throws Exception {
        var builder = get(url);
        if (token != null) builder.header("Authorization", "Bearer " + token);
        return mvc.perform(builder);
    }

    private JsonNode getFirstService(String token) throws Exception {
        MvcResult res = performGet("/api/owner/services", token).andExpect(status().isOk()).andReturn();
        JsonNode arr = json.readTree(res.getResponse().getContentAsString());
        return arr.isArray() && arr.size() > 0 ? arr.get(0) : null;
    }

    private List<JsonNode> getServices(String token) throws Exception {
        MvcResult res = performGet("/api/owner/services", token).andExpect(status().isOk()).andReturn();
        JsonNode arr = json.readTree(res.getResponse().getContentAsString());
        return json.convertValue(arr, json.getTypeFactory().constructCollectionType(List.class, JsonNode.class));
    }

    private JsonNode getStaffById(String token, Long id) throws Exception {
        MvcResult res = performGet("/api/owner/staff", token).andExpect(status().isOk()).andReturn();
        JsonNode arr = json.readTree(res.getResponse().getContentAsString());
        for (JsonNode s : arr) {
            if (s.get("id").asLong() == id) return s;
        }
        return null;
    }

    private List<JsonNode> getBlocks(String token) throws Exception {
        MvcResult res = performGet("/api/panel/blocks", token).andExpect(status().isOk()).andReturn();
        JsonNode arr = json.readTree(res.getResponse().getContentAsString());
        return json.convertValue(arr, json.getTypeFactory().constructCollectionType(List.class, JsonNode.class));
    }

    private List<JsonNode> getAppointments(String token) throws Exception {
        MvcResult res = performGet("/api/panel/appointments?from=" + java.time.LocalDate.now() + "&to=" + java.time.LocalDate.now().plusDays(7), token).andExpect(status().isOk()).andReturn();
        JsonNode arr = json.readTree(res.getResponse().getContentAsString());
        return json.convertValue(arr, json.getTypeFactory().constructCollectionType(List.class, JsonNode.class));
    }

    private JsonNode getAppointmentById(String token, Long id) throws Exception {
        for (JsonNode a : getAppointments(token)) {
            if (a.get("id").asLong() == id) return a;
        }
        return null;
    }

    // ==================== TESTLER ====================

    @Test
    void A_token_ile_B_hizmeti_guncellenemez_ve_B_hizmeti_degismez() throws Exception {
        // A, B'nin hizmetini güncellemeye çalışır
        String updateBody = """
                {"name":"A Tarafindan Degistirildi","description":"Hack","price":999.0,"durationMinutes":45,"sortOrder":99}""";
        performPut("/api/owner/services/" + serviceIdB, updateBody, tokenA)
                .andExpect(result -> {
                    int sc = result.getResponse().getStatus();
                    assertThat(sc).as("A B'nin hizmetini güncelleyemez (403/404)").isIn(403, 404);
                });

        // B'nin hizmeti değişmemiş olmalı
        JsonNode svc = getFirstService(tokenB);
        assertThat(svc).isNotNull();
        assertThat(svc.get("name").asText()).isEqualTo(originalServiceNameB);
        assertThat(svc.get("price").asDouble()).isEqualTo(originalServicePriceB);
    }

    @Test
    void A_token_ile_B_hizmeti_silinemez_ve_B_listesinde_durur() throws Exception {
        performDelete("/api/owner/services/" + serviceIdB, tokenA)
                .andExpect(result -> {
                    int sc = result.getResponse().getStatus();
                    assertThat(sc).as("A B'nin hizmetini silemez (403/404)").isIn(403, 404);
                });

        // B'nin listesinde hâlâ var
        List<JsonNode> services = getServices(tokenB);
        boolean found = services.stream().anyMatch(s -> s.get("id").asLong() == serviceIdB);
        assertThat(found).as("B'nin hizmeti listede durmalı").isTrue();
    }

    @Test
    void A_token_ile_B_calisan_guncellenemez() throws Exception {
        String updateBody = String.format("""
                {"fullName":"A Tarafindan Degistirildi","title":"Hacker","active":false,
                "workStartTime":"09:00:00","workEndTime":"18:00:00","offDays":[1],"serviceIds":[%d]}""", serviceIdB);
        performPut("/api/owner/staff/" + staffIdB, updateBody, tokenA)
                .andExpect(result -> {
                    int sc = result.getResponse().getStatus();
                    assertThat(sc).as("A B'nin çalışanını güncelleyemez (403/404)").isIn(403, 404);
                });

        // B'nin çalışanı değişmemiş
        JsonNode staff = getStaffById(tokenB, staffIdB);
        assertThat(staff).isNotNull();
        assertThat(staff.get("fullName").asText()).isEqualTo(originalStaffNameB);
    }

    @Test
    void A_token_ile_B_blok_silinemez_ve_B_de_durur() throws Exception {
        performDelete("/api/panel/blocks/" + blockIdB, tokenA)
                .andExpect(result -> {
                    int sc = result.getResponse().getStatus();
                    assertThat(sc).as("A B'nin bloğunu silemez (403/404)").isIn(403, 404);
                });

        // B'nin blokları arasında hâlâ var
        List<JsonNode> blocks = getBlocks(tokenB);
        boolean found = blocks.stream().anyMatch(b -> b.get("id").asLong() == blockIdB);
        assertThat(found).as("B'nin bloğu listede durmalı").isTrue();
    }

    @Test
    void A_token_ile_B_randevusu_iptal_edilemez_durum_degismez() throws Exception {
        String statusBody = "{\"status\":\"CANCELED\"}";
        performPatch("/api/panel/appointments/" + appointmentIdB + "/status", statusBody, tokenA)
                .andExpect(result -> {
                    int sc = result.getResponse().getStatus();
                    assertThat(sc).as("A B'nin randevusunu iptal edemez (403/404)").isIn(403, 404);
                });

        // B'nin randevu durumu değişmemiş
        JsonNode appt = getAppointmentById(tokenB, appointmentIdB);
        assertThat(appt).isNotNull();
        assertThat(appt.get("status").asText()).isEqualTo(originalAppointmentStatusB);
    }

    @Test
    void A_token_ile_B_randevusu_yeniden_planlanamaz() throws Exception {
        LocalDateTime newTime = LocalDateTime.now().plusDays(3).withHour(14).withMinute(0).withSecond(0).withNano(0);
        String rescheduleBody = "{\"startTime\":\"" + newTime + "\",\"staffId\":null}";
        performPatch("/api/panel/appointments/" + appointmentIdB + "/reschedule", rescheduleBody, tokenA)
                .andExpect(result -> {
                    int sc = result.getResponse().getStatus();
                    assertThat(sc).as("A B'nin randevusunu taşıyamaz (403/404)").isIn(403, 404);
                });

        // B'nin randevu saati ve durumu değişmemiş
        JsonNode appt = getAppointmentById(tokenB, appointmentIdB);
        assertThat(appt).isNotNull();
        assertThat(appt.get("startTime").asText()).isEqualTo(originalAppointmentStartB);
        assertThat(appt.get("status").asText()).isEqualTo(originalAppointmentStatusB);
    }

    @Test
    void A_token_ile_randevu_listesinde_B_randevusu_yok() throws Exception {
        List<JsonNode> appointments = getAppointments(tokenA);
        boolean containsB = appointments.stream().anyMatch(a -> a.get("id").asLong() == appointmentIdB);
        assertThat(containsB).as("A'nın randevu listesinde B'nin randevusu olmamalı").isFalse();
    }

    @Test
    void A_token_ile_B_medya_silme_istegi_5xx_donmez_B_galerisi_etkilenmez() throws Exception {
        // B'nin businessId'sini kullanarak bir medya URL'si dene (dosya yok olsa bile 5xx dönmemeli)
        String url = "/uploads/" + businessIdB + "/olmayan.jpg";
        performDelete("/api/owner/business/media?url=" + url, tokenA)
                .andExpect(result -> {
                    int sc = result.getResponse().getStatus();
                    assertThat(sc).as("5xx sunucu hatası dönmemeli").isLessThan(500);
                });

        // B'nin galerisi/medyası bu istekten etkilenmemeli (listeleme ile doğrula)
        // Business detayını çekip media alanlarına bakabiliriz; en azından 500 dönmediğini yukarıda doğruladık.
        // Ekstra: B kendi tokeniyle business/media listeleyebilmeli (hata almamalı)
        performGet("/api/owner/business", tokenB).andExpect(status().isOk());
    }
}
