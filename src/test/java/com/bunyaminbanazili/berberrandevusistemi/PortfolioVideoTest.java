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
 * Portfolyo video yükleme ve paylaşılan URL etiketi testleri.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties",
        properties = {"app.email-verification-required=false"})
class PortfolioVideoTest {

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
    Long serviceId;

    @BeforeEach
    void setup() throws Exception {
        // İşletme sahibi (o da personeldir) kaydı
        email = "portfoliovideo" + System.nanoTime() + "@test.com";
        String body = "{\"businessName\":\"PortfolioVideo Salon\",\"fullName\":\"PortfolioVideo Sahibi\",\"email\":\"" + email
                + "\",\"password\":\"guclu-sifre-1x7\",\"phoneNumber\":\"05391112266\"}";
        mvc.perform(post("/api/auth/register-business").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());

        JsonNode r = login("guclu-sifre-1x7");
        accessToken = r.get("accessToken").asText();

        // İşletme bilgilerini al
        JsonNode biz = json.readTree(mvc.perform(get("/api/owner/business")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        businessSlug = biz.get("slug").asText();
        businessId = biz.get("id").asLong();

        // Aktif hizmet oluştur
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

    private JsonNode getPanelMe() throws Exception {
        return json.readTree(mvc.perform(get("/api/panel/me")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private JsonNode getOwnerBusiness() throws Exception {
        return json.readTree(mvc.perform(get("/api/owner/business")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private void deletePortfolioItem(String url) throws Exception {
        mvc.perform(delete("/api/panel/me/portfolio")
                        .header("Authorization", "Bearer " + accessToken)
                        .param("url", url))
                .andExpect(status().isOk());
    }

    private void deleteBusinessMedia(String url) throws Exception {
        mvc.perform(delete("/api/owner/business/media")
                        .header("Authorization", "Bearer " + accessToken)
                        .param("url", url))
                .andExpect(status().isOk());
    }

    private JsonNode tagBusinessMedia(String url, Long serviceId, String caption) throws Exception {
        String body = json.writeValueAsString(new MediaTagRequest(url, serviceId, caption));
        return json.readTree(mvc.perform(put("/api/owner/business/media/tag")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
    }

    private JsonNode updatePanelMePortfolioImages(String... urls) throws Exception {
        StringBuilder sb = new StringBuilder("{\"portfolioImages\":[");
        for (int i = 0; i < urls.length; i++) {
            if (i > 0) sb.append(",");
            sb.append("\"").append(urls[i]).append("\"");
        }
        sb.append("]}");
        return json.readTree(mvc.perform(put("/api/panel/me")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON).content(sb.toString()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    // --- Testler ---

    @Test
    void portfoyeMp4Yukle_200_veUrlMp4IleBiter() throws Exception {
        MockMultipartFile file = new MockMultipartFile("files", "klip.mp4", "video/mp4", PlatformFlowTest.MP4_FTYP);
        MvcResult result = mvc.perform(multipart("/api/panel/me/portfolio").file(file)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk()).andReturn();
        JsonNode staff = json.readTree(result.getResponse().getContentAsString());
        JsonNode portfolioImages = staff.get("portfolioImages");
        assertThat(portfolioImages.size()).isEqualTo(1);
        String url = portfolioImages.get(0).asText();
        assertThat(url.toLowerCase()).endsWith(".mp4");
    }

    @Test
    void portfoye30MbUstuMp4Yukle_400() throws Exception {
        byte[] big = new byte[30 * 1024 * 1024 + 1];
        System.arraycopy(PlatformFlowTest.MP4_FTYP, 0, big, 0, PlatformFlowTest.MP4_FTYP.length);
        MockMultipartFile file = new MockMultipartFile("files", "buyuk.mp4", "video/mp4", big);
        mvc.perform(multipart("/api/panel/me/portfolio").file(file)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isBadRequest());
    }

    @Test void onVideoTekTekYukle_hepsi200_onbirinci_400_veSayi10() throws Exception {
        for (int i = 0; i < 10; i++) {
            MockMultipartFile file = new MockMultipartFile("files", "klip" + i + ".mp4", "video/mp4", PlatformFlowTest.MP4_FTYP);
            mvc.perform(multipart("/api/panel/me/portfolio").file(file)
                            .header("Authorization", "Bearer " + accessToken))
                    .andExpect(status().isOk());
        }
        // 11. video
        MockMultipartFile file11 = new MockMultipartFile("files", "klip11.mp4", "video/mp4", PlatformFlowTest.MP4_FTYP);
        mvc.perform(multipart("/api/panel/me/portfolio").file(file11)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isBadRequest());

        // Portfolyodaki .mp4 sayısı 10 olmalı
        JsonNode panel = getPanelMe();
        JsonNode portfolioImages = panel.get("portfolioImages");
        int count = 0;
        for (JsonNode node : portfolioImages) {
            String url = node.asText();
            if (url.toLowerCase().endsWith(".mp4")) count++;
        }
        assertThat(count).isEqualTo(10);
    }

    @Test
    void paylasilanUrl_etiketKorunur_sonraSilinir() throws Exception {
        // 1. Galeriye fotoğraf yükle
        byte[] img = validJpeg();
        MockMultipartFile galleryFile = new MockMultipartFile("files", "foto.jpg", MediaType.IMAGE_JPEG_VALUE, img);
        MvcResult galleryResult = mvc.perform(multipart("/api/owner/business/media").file(galleryFile)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk()).andReturn();
        JsonNode galleryResp = json.readTree(galleryResult.getResponse().getContentAsString());
        String sharedUrl = galleryResp.get("galleryImages").get(0).asText();

        // 2. PUT /api/panel/me ile portfolioImages=[sharedUrl]
        updatePanelMePortfolioImages(sharedUrl);

        // 3. PUT /api/owner/business/media/tag ile caption 'Ortak' etiketle (serviceId null)
        tagBusinessMedia(sharedUrl, null, "Ortak");

        // 4. DELETE /api/panel/me/portfolio?url=sharedUrl
        deletePortfolioItem(sharedUrl);

        // 5. MediaTagRepository.findByBusinessIdAndUrl(businessId, sharedUrl) DOLU olmalı
        assertThat(mediaTagRepository.findByBusinessIdAndUrl(businessId, sharedUrl)).isPresent();

        // 6. DELETE /api/owner/business/media?url=sharedUrl
        deleteBusinessMedia(sharedUrl);

        // 7. Artık MediaTagRepository.findByBusinessIdAndUrl(businessId, sharedUrl) BOŞ olmalı
        assertThat(mediaTagRepository.findByBusinessIdAndUrl(businessId, sharedUrl)).isEmpty();
    }

    // MediaTagRequest record'u test içinde kullanım için (MediaTagTest ile aynı)
    private record MediaTagRequest(String url, Long serviceId, String caption) {}
}
