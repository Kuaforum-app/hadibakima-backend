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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Personel portfolyo etiketi uç testleri.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties",
        properties = {"app.email-verification-required=false"})
class PortfolioTagTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;
    @Autowired
    com.bunyaminbanazili.berberrandevusistemi.repository.MediaTagRepository mediaTagRepository;

    String email;
    String accessToken;
    String businessSlug;
    Long businessId;
    Long serviceId1;
    Long serviceId2;
    String portfolioUrl;

    @BeforeEach
    void setup() throws Exception {
        // İşletme sahibi (o da personeldir) kaydı
        email = "portfoliotag" + System.nanoTime() + "@test.com";
        String body = "{\"businessName\":\"PortfolioTag Salon\",\"fullName\":\"PortfolioTag Sahibi\",\"email\":\"" + email
                + "\",\"password\":\"guclu-sifre-1x7\",\"phoneNumber\":\"05391112266\"}";
        mvc.perform(post("/api/auth/register-business").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());

        JsonNode r = login("guclu-sifre-1x7");
        accessToken = r.get("accessToken").asText();

        // İşletme bilgilerini al (public endpoint için slug, panel için businessId)
        JsonNode biz = json.readTree(mvc.perform(get("/api/owner/business")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        businessSlug = biz.get("slug").asText();
        businessId = biz.get("id").asLong();

        // İki aktif hizmet oluştur
        String svcBody1 = "{\"name\":\"Saç Kesimi\",\"price\":100,\"durationMinutes\":30,\"active\":true}";
        JsonNode svc1 = json.readTree(mvc.perform(post("/api/owner/services")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON).content(svcBody1))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        serviceId1 = svc1.get("id").asLong();

        String svcBody2 = "{\"name\":\"Sakal Kesimi\",\"price\":80,\"durationMinutes\":20,\"active\":true}";
        JsonNode svc2 = json.readTree(mvc.perform(post("/api/owner/services")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON).content(svcBody2))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        serviceId2 = svc2.get("id").asLong();

        // Personelin (sahibin) sunduğu hizmetleri ayarla: sadece birinciyi ver
        String panelServicesBody = "{\"serviceIds\":[" + serviceId1 + "]}";
        mvc.perform(put("/api/panel/me/services")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON).content(panelServicesBody))
                .andExpect(status().isOk());

        // Portfolyoya bir fotoğraf yükle
        byte[] img = validJpeg();
        MockMultipartFile file = new MockMultipartFile("files", "portfolio.jpg", MediaType.IMAGE_JPEG_VALUE, img);
        MvcResult result = mvc.perform(multipart("/api/panel/me/portfolio").file(file)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk()).andReturn();
        JsonNode staff = json.readTree(result.getResponse().getContentAsString());
        portfolioUrl = staff.get("portfolioImages").get(0).asText();
    }

    private JsonNode login(String password) throws Exception {
        return json.readTree(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private byte[] validJpeg() {
        byte[] data = new byte[2000];
        data[0] = (byte) 0xFF;
        data[1] = (byte) 0xD8;
        data[2] = (byte) 0xFF;
        data[3] = (byte) 0xE0;
        for (int i = 4; i < data.length; i++) {
            data[i] = (byte) 0x00;
        }
        return data;
    }

    private JsonNode tagMyPortfolio(String url, Long serviceId, String caption) throws Exception {
        String body = json.writeValueAsString(new MediaTagRequest(url, serviceId, caption));
        return json.readTree(mvc.perform(put("/api/panel/me/portfolio/tag")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andReturn().getResponse().getContentAsString());
    }

    private JsonNode getPanelMe() throws Exception {
        return json.readTree(mvc.perform(get("/api/panel/me")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private JsonNode getPublicBusiness() throws Exception {
        return json.readTree(mvc.perform(get("/api/public/businesses/" + businessSlug))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private void updatePanelServices(Long... serviceIds) throws Exception {
        StringBuilder sb = new StringBuilder("{\"serviceIds\":[");
        for (int i = 0; i < serviceIds.length; i++) {
            if (i > 0) sb.append(",");
            sb.append(serviceIds[i]);
        }
        sb.append("]}");
        mvc.perform(put("/api/panel/me/services")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON).content(sb.toString()))
                .andExpect(status().isOk());
    }

    private void deletePortfolioItem(String url) throws Exception {
        mvc.perform(delete("/api/panel/me/portfolio")
                        .header("Authorization", "Bearer " + accessToken)
                        .param("url", url))
                .andExpect(status().isOk());
    }

    // --- Testler ---

    @Test
    void sahipKendiHizmetiyleEtiketler_panelVePublicDogru() throws Exception {
        // Birinci hizmetle + caption ile etiketle
        JsonNode resp = tagMyPortfolio(portfolioUrl, serviceId1, "Skin Fade");
        assertThat(resp.get("portfolioItems").get(0).get("serviceId").asLong()).isEqualTo(serviceId1);
        assertThat(resp.get("portfolioItems").get(0).get("caption").asText()).isEqualTo("Skin Fade");

        // Panel (GET /api/panel/me) yanıtında da aynı
        JsonNode panel = getPanelMe();
        assertThat(panel.get("portfolioItems").get(0).get("serviceId").asLong()).isEqualTo(serviceId1);
        assertThat(panel.get("portfolioItems").get(0).get("caption").asText()).isEqualTo("Skin Fade");

        // Herkese açık işletme kartındaki personel portfolyosunda da aynı
        JsonNode pub = getPublicBusiness();
        JsonNode staffArr = pub.get("staff");
        assertThat(staffArr.size()).isGreaterThan(0);
        JsonNode staff0 = staffArr.get(0);
        assertThat(staff0.get("portfolioItems").get(0).get("serviceId").asLong()).isEqualTo(serviceId1);
        assertThat(staff0.get("portfolioItems").get(0).get("caption").asText()).isEqualTo("Skin Fade");
    }

    @Test
    void vermedigiHizmetleEtiket_400() throws Exception {
        // İkinci hizmet (panelde vermediği) ile etiketleme dene
        String body = json.writeValueAsString(new MediaTagRequest(portfolioUrl, serviceId2, "Test"));
        mvc.perform(put("/api/panel/me/portfolio/tag")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());

        // Etiket olmamalı (serviceId null)
        JsonNode panel = getPanelMe();
        assertThat(panel.get("portfolioItems").get(0).get("serviceId").isNull()).isTrue();
    }

    @Test
    void portfolyodeOlmayanUrl_404() throws Exception {
        String fakeUrl = "https://example.com/olmayan.jpg";
        String body = json.writeValueAsString(new MediaTagRequest(fakeUrl, serviceId1, "Test"));
        mvc.perform(put("/api/panel/me/portfolio/tag")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isNotFound());
    }

    @Test
    void etiketSonraHizmetBirakildi_publicNull_panelDurur() throws Exception {
        // Önce etiketle
        tagMyPortfolio(portfolioUrl, serviceId1, "Etiketli");

        // Panel hizmetlerini güncelle: boş liste gönder (hizmeti bırak)
        updatePanelServices();

        // Panel (GET /api/panel/me) yanıtında serviceId durur
        JsonNode panel = getPanelMe();
        assertThat(panel.get("portfolioItems").get(0).get("serviceId").asLong()).isEqualTo(serviceId1);

        // Herkese açık kartta serviceId null
        JsonNode pub = getPublicBusiness();
        JsonNode staffArr = pub.get("staff");
        JsonNode staff0 = staffArr.get(0);
        assertThat(staff0.get("portfolioItems").get(0).get("serviceId").isNull()).isTrue();
    }

    @Test
    void portfolyoSilindigindeMediaTagRepositoryTemizlenir() throws Exception {
        // Önce etiketle
        tagMyPortfolio(portfolioUrl, serviceId1, "Silinecek");

        // Portfolyodan sil
        deletePortfolioItem(portfolioUrl);

        // MediaTagRepository.findByBusinessIdAndUrl(businessId, url) boş olmalı
        assertThat(mediaTagRepository.findByBusinessIdAndUrl(businessId, portfolioUrl)).isEmpty();
    }

    // MediaTagRequest record'u test içinde kullanım için (MediaTagTest ile aynı)
    private record MediaTagRequest(String url, Long serviceId, String caption) {}
}
