package com.bunyaminbanazili.berberrandevusistemi;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.bunyaminbanazili.berberrandevusistemi.enums.SubscriptionPlan;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessRepository;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Abonelik paketi sınırları testleri.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties",
        properties = {"app.email-verification-required=false"})
class SubscriptionPlanTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;
    @Autowired
    BusinessRepository businessRepository;

    String email;
    String accessToken;
    Long businessId;
    Long serviceId;

    @BeforeEach
    void setup() throws Exception {
        // İşletme sahibi kaydı (deneme = PRO)
        email = "subplan" + System.nanoTime() + "@test.com";
        String body = "{\"businessName\":\"SubPlan Salon\",\"fullName\":\"SubPlan Sahibi\",\"email\":\"" + email
                + "\",\"password\":\"guclu-sifre-1x7\",\"phoneNumber\":\"05391112277\"}";
        mvc.perform(post("/api/auth/register-business").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());

        JsonNode r = login("guclu-sifre-1x7");
        accessToken = r.get("accessToken").asText();

        // İşletme bilgilerini al
        JsonNode biz = json.readTree(mvc.perform(get("/api/owner/business")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        businessId = biz.get("id").asLong();

        // Aktif hizmet oluştur (portfolyo yüklemesi için gerekli)
        String svcBody = "{\"name\":\"Saç Kesimi\",\"price\":100,\"durationMinutes\":30,\"active\":true}";
        JsonNode svc = json.readTree(mvc.perform(post("/api/owner/services")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON).content(svcBody))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        serviceId = svc.get("id").asLong();

        // Personelin (sahibin) sunduğu hizmetleri ayarla
        String panelServicesBody = "{\"serviceIds\":[" + serviceId + "]}";
        mvc.perform(put("/api/panel/me/services")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON).content(panelServicesBody))
                .andExpect(status().isOk());
    }

    private JsonNode login(String password) throws Exception {
        return json.readTree(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private JsonNode getOwnerBusiness() throws Exception {
        return json.readTree(mvc.perform(get("/api/owner/business")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private JsonNode createStaff(Map<String, Object> body) throws Exception {
        return json.readTree(mvc.perform(post("/api/owner/staff")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)))
                .andReturn().getResponse().getContentAsString());
    }

    private MvcResult uploadBusinessMedia(byte[] content) throws Exception {
        MockMultipartFile file = new MockMultipartFile("files", "klip.mp4", "video/mp4", content);
        return mvc.perform(multipart("/api/owner/business/media").file(file)
                        .header("Authorization", "Bearer " + accessToken))
                .andReturn();
    }

    private MvcResult uploadPortfolioVideo(byte[] content) throws Exception {
        MockMultipartFile file = new MockMultipartFile("files", "klip.mp4", "video/mp4", content);
        return mvc.perform(multipart("/api/panel/me/portfolio").file(file)
                        .header("Authorization", "Bearer " + accessToken))
                .andReturn();
    }

    private MvcResult getStats() throws Exception {
        return mvc.perform(get("/api/panel/stats")
                        .header("Authorization", "Bearer " + accessToken))
                .andReturn();
    }

    private void changePlan(SubscriptionPlan plan) {
        var business = businessRepository.findById(businessId).orElseThrow();
        business.setPlan(plan);
        businessRepository.save(business);
    }

    private Map<String, Object> staffBody(String uniqueEmail, String title) {
        Map<String, Object> body = new HashMap<>();
        body.put("fullName", "Personel Adı");
        body.put("email", uniqueEmail);
        body.put("password", "guclu-sifre-1x7");
        body.put("phoneNumber", "05391112288");
        body.put("title", title);
        body.put("serviceIds", new java.util.ArrayList<Long>());
        return body;
    }

    // --- Testler ---

    @Test
    void yeniKayit_proPaketiVeSinirlar() throws Exception {
        JsonNode biz = getOwnerBusiness();
        assertThat(biz.get("plan").asText()).isEqualTo("PRO");
        assertThat(biz.get("maxStaff").asInt()).isEqualTo(5);
        assertThat(biz.get("videoAllowed").asBoolean()).isTrue();
        assertThat(biz.get("statsAllowed").asBoolean()).isTrue();
    }

    @Test
    void baslangicPaketi_personelSiniri() throws Exception {
        changePlan(SubscriptionPlan.BASLANGIC);
        JsonNode biz = getOwnerBusiness();
        assertThat(biz.get("plan").asText()).isEqualTo("BASLANGIC");
        assertThat(biz.get("maxStaff").asInt()).isEqualTo(2);
        assertThat(biz.get("videoAllowed").asBoolean()).isFalse();
        assertThat(biz.get("statsAllowed").asBoolean()).isFalse();

        // 1. personel (sahip + 1 = 2) -> 2xx
        JsonNode resp1 = createStaff(staffBody("staff1-" + System.nanoTime() + "@test.com", "Usta"));
        assertThat(resp1.get("id")).isNotNull();

        // 2. personel -> 403
        mvc.perform(post("/api/owner/staff")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(staffBody("staff2-" + System.nanoTime() + "@test.com", "Kalfa"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void baslangicPaketi_videoVeIstatistikYasak() throws Exception {
        changePlan(SubscriptionPlan.BASLANGIC);

        // İşletme medyası mp4 -> 403
        MvcResult res1 = uploadBusinessMedia(PlatformFlowTest.MP4_FTYP);
        assertThat(res1.getResponse().getStatus()).isEqualTo(403);

        // Portfolyo mp4 -> 403
        MvcResult res2 = uploadPortfolioVideo(PlatformFlowTest.MP4_FTYP);
        assertThat(res2.getResponse().getStatus()).isEqualTo(403);

        // İstatistik -> 403
        MvcResult res3 = getStats();
        assertThat(res3.getResponse().getStatus()).isEqualTo(403);
    }

    @Test
    void proPaketi_personelSiniriSonraPremium() throws Exception {
        // PRO: max 5 personel (sahip dahil)
        // 4 personel oluştur -> hepsi 2xx (toplam 5)
        for (int i = 0; i < 4; i++) {
            JsonNode resp = createStaff(staffBody("staffpro" + i + "-" + System.nanoTime() + "@test.com", "Usta"));
            assertThat(resp.get("id")).isNotNull();
        }
        // 5. personel -> 403
        mvc.perform(post("/api/owner/staff")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(staffBody("staffpro5-" + System.nanoTime() + "@test.com", "Kalfa"))))
                .andExpect(status().isForbidden());

        // PREMIUM'a çek
        changePlan(SubscriptionPlan.PREMIUM);
        // Aynı istek artık 2xx
        JsonNode resp = createStaff(staffBody("staffprem-" + System.nanoTime() + "@test.com", "Usta"));
        assertThat(resp.get("id")).isNotNull();

        // GET /api/owner/business -> maxStaff null
        JsonNode biz = getOwnerBusiness();
        assertThat(biz.get("plan").asText()).isEqualTo("PREMIUM");
        assertThat(biz.get("maxStaff").isNull()).isTrue();
    }

    @Test
    void proPaketi_videoVeIstatistikIzinli_sonraBaslangic_medyaSilinmez() throws Exception {
        // PRO: mp4 işletme medyası yükle -> 200
        MvcResult uploadRes = uploadBusinessMedia(PlatformFlowTest.MP4_FTYP);
        assertThat(uploadRes.getResponse().getStatus()).isEqualTo(200);
        JsonNode uploadResp = json.readTree(uploadRes.getResponse().getContentAsString());
        // videos listesinde 1 eleman olmalı
        assertThat(uploadResp.get("videos").size()).isEqualTo(1);

        // İstatistik -> 200
        MvcResult statsRes = getStats();
        assertThat(statsRes.getResponse().getStatus()).isEqualTo(200);

        // BASLANGIC'a çek
        changePlan(SubscriptionPlan.BASLANGIC);
        JsonNode biz = getOwnerBusiness();
        assertThat(biz.get("plan").asText()).isEqualTo("BASLANGIC");
        assertThat(biz.get("videoAllowed").asBoolean()).isFalse();
        assertThat(biz.get("statsAllowed").asBoolean()).isFalse();

        // Mevcut videolar silinmemeli: videos listesi hala 1 eleman
        assertThat(biz.get("videos").size()).isEqualTo(1);
    }
}
