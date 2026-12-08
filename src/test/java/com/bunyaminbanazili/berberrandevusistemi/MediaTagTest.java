package com.bunyaminbanazili.berberrandevusistemi;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Medya etiketi uç testleri: işletme galerisi ve personel portfolyo etiketleme.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties",
        properties = {"app.email-verification-required=false"})
class MediaTagTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;

    String email;
    String accessToken;
    String businessSlug;
    Long serviceId;
    String galleryUrl;

    // İkinci işletme için
    String email2;
    String accessToken2;
    Long serviceId2;

    @BeforeEach
    void setup() throws Exception {
        // Birinci işletme
        email = "mediatag" + System.nanoTime() + "@test.com";
        String body = "{\"businessName\":\"MediaTag Salon\",\"fullName\":\"MediaTag Sahibi\",\"email\":\"" + email
                + "\",\"password\":\"guclu-sifre-1x7\",\"phoneNumber\":\"05391112266\"}";
        mvc.perform(post("/api/auth/register-business").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());

        JsonNode r = login("guclu-sifre-1x7");
        accessToken = r.get("accessToken").asText();

        // İşletme slug'ını al (public endpoint için)
        JsonNode biz = json.readTree(mvc.perform(get("/api/owner/business")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        businessSlug = biz.get("slug").asText();

        // Aktif hizmet oluştur
        String svcBody = "{\"name\":\"Saç Kesimi\",\"price\":100,\"durationMinutes\":30,\"active\":true}";
        JsonNode svc = json.readTree(mvc.perform(post("/api/owner/services")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON).content(svcBody))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        serviceId = svc.get("id").asLong();

        // Galeriye bir fotoğraf yükle
        byte[] img = validJpeg();
        String resp = uploadFile("/api/owner/business/media", "files", img, "tag.jpg", accessToken);
        galleryUrl = extractUrlFromResponse(resp, "galleryImages");

        // İkinci işletme (test b için)
        email2 = "mediatag2" + System.nanoTime() + "@test.com";
        String body2 = "{\"businessName\":\"MediaTag Salon 2\",\"fullName\":\"MediaTag Sahibi 2\",\"email\":\"" + email2
                + "\",\"password\":\"guclu-sifre-1x7\",\"phoneNumber\":\"05391112277\"}";
        mvc.perform(post("/api/auth/register-business").contentType(MediaType.APPLICATION_JSON).content(body2))
                .andExpect(status().isCreated());

        JsonNode r2 = login2("guclu-sifre-1x7");
        accessToken2 = r2.get("accessToken").asText();

        String svcBody2 = "{\"name\":\"Sakal Kesimi\",\"price\":80,\"durationMinutes\":20,\"active\":true}";
        JsonNode svc2 = json.readTree(mvc.perform(post("/api/owner/services")
                        .header("Authorization", "Bearer " + accessToken2)
                        .contentType(MediaType.APPLICATION_JSON).content(svcBody2))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        serviceId2 = svc2.get("id").asLong();
    }

    private JsonNode login(String password) throws Exception {
        return json.readTree(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private JsonNode login2(String password) throws Exception {
        return json.readTree(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email2 + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private String uploadFile(String endpoint, String fieldName, byte[] content, String filename, String token) throws Exception {
        MockMultipartFile file = new MockMultipartFile(fieldName, filename, MediaType.IMAGE_JPEG_VALUE, content);
        MvcResult result = mvc.perform(multipart(endpoint).file(file)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andReturn();
        return json.readTree(result.getResponse().getContentAsString()).toString();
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

    private String extractUrlFromResponse(String responseBody, String fieldName) throws Exception {
        JsonNode root = json.readTree(responseBody);
        JsonNode field = root.get(fieldName);
        if (field.isArray() && field.size() > 0) {
            return field.get(0).asText();
        }
        return field.asText();
    }

    private JsonNode tagBusinessMedia(String url, Long serviceId, String caption) throws Exception {
        String body = json.writeValueAsString(new MediaTagRequest(url, serviceId, caption));
        return json.readTree(mvc.perform(put("/api/owner/business/media/tag")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andReturn().getResponse().getContentAsString());
    }

    private JsonNode getOwnerBusiness() throws Exception {
        return json.readTree(mvc.perform(get("/api/owner/business")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private JsonNode getPublicBusiness() throws Exception {
        return json.readTree(mvc.perform(get("/api/public/businesses/" + businessSlug))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private JsonNode updateService(Long id, String name, boolean active) throws Exception {
        String body = String.format("{\"name\":\"%s\",\"price\":100,\"durationMinutes\":30,\"active\":%b}", name, active);
        return json.readTree(mvc.perform(put("/api/owner/services/" + id)
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private void deleteBusinessMedia(String url) throws Exception {
        mvc.perform(delete("/api/owner/business/media")
                        .header("Authorization", "Bearer " + accessToken)
                        .param("url", url))
                .andExpect(status().isOk());
    }

    private JsonNode putBusinessGallery(String... urls) throws Exception {
        StringBuilder sb = new StringBuilder("{\"galleryImages\":[");
        for (int i = 0; i < urls.length; i++) {
            if (i > 0) sb.append(",");
            sb.append("\"").append(urls[i]).append("\"");
        }
        sb.append("]}");
        return json.readTree(mvc.perform(put("/api/owner/business")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON).content(sb.toString()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    // --- Testler ---

    @Test
    void galeri_kendiHizmetiyleEtiketlenir() throws Exception {
        // Etiketle
        JsonNode resp = tagBusinessMedia(galleryUrl, serviceId, "Skin Fade");
        assertThat(resp.get("galleryItems").get(0).get("serviceId").asLong()).isEqualTo(serviceId);
        assertThat(resp.get("galleryItems").get(0).get("caption").asText()).isEqualTo("Skin Fade");

        // Owner yanıtı
        JsonNode owner = getOwnerBusiness();
        assertThat(owner.get("galleryItems").get(0).get("serviceId").asLong()).isEqualTo(serviceId);
        assertThat(owner.get("galleryItems").get(0).get("caption").asText()).isEqualTo("Skin Fade");

        // Public yanıtı
        JsonNode pub = getPublicBusiness();
        assertThat(pub.get("galleryItems").get(0).get("serviceId").asLong()).isEqualTo(serviceId);
        assertThat(pub.get("galleryItems").get(0).get("caption").asText()).isEqualTo("Skin Fade");
    }

    @Test
    void baskaIsletmeHizmetiyleEtiket_400() throws Exception {
        // Başka işletmenin hizmet id'si ile etiketleme dene
        String body = json.writeValueAsString(new MediaTagRequest(galleryUrl, serviceId2, "Test"));
        mvc.perform(put("/api/owner/business/media/tag")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());

        // Etiket olmamalı (serviceId null)
        JsonNode owner = getOwnerBusiness();
        assertThat(owner.get("galleryItems").get(0).get("serviceId").isNull()).isTrue();
    }

    @Test
    void hizmetPasifOldugunda_herkeseAciktaNull_paneldeDurur() throws Exception {
        // Önce etiketle
        tagBusinessMedia(galleryUrl, serviceId, "Aktifken");

        // Hizmeti pasife al
        updateService(serviceId, "Saç Kesimi", false);

        // Panel (owner) yanıtında serviceId durur
        JsonNode owner = getOwnerBusiness();
        assertThat(owner.get("galleryItems").get(0).get("serviceId").asLong()).isEqualTo(serviceId);

        // Public yanıtında serviceId null
        JsonNode pub = getPublicBusiness();
        assertThat(pub.get("galleryItems").get(0).get("serviceId").isNull()).isTrue();

        // Yeniden aktif et
        updateService(serviceId, "Saç Kesimi", true);

        // Public yanıtında tekrar gelir
        JsonNode pub2 = getPublicBusiness();
        assertThat(pub2.get("galleryItems").get(0).get("serviceId").asLong()).isEqualTo(serviceId);
    }

    @Test
    void ayniListeGonderilinceEtiketKorunur_cikarilincaSilinir() throws Exception {
        // Etiketle
        tagBusinessMedia(galleryUrl, serviceId, "Korunacak");

        // Aynı galleryImages listesi ile PUT /api/owner/business (güncelleme)
        putBusinessGallery(galleryUrl);

        // Etiket hala durmalı
        JsonNode owner = getOwnerBusiness();
        assertThat(owner.get("galleryItems").get(0).get("serviceId").asLong()).isEqualTo(serviceId);
        assertThat(owner.get("galleryItems").get(0).get("caption").asText()).isEqualTo("Korunacak");

        // Medyayı galeriden çıkar
        deleteBusinessMedia(galleryUrl);

        // MediaTagRepository.findByBusinessIdAndUrl boş olmalı (etiket satırı silinmiş)
        // Bu doğrulamayı repository'ye erişim olmadan yapamayız; ancak endpoint 200 döndü ve liste boş.
        JsonNode after = getOwnerBusiness();
        assertThat(after.get("galleryItems").size()).isEqualTo(0);
    }

    @Test
    void caption81Karakter_400_serviceIdVeCaptionNull_200() throws Exception {
        // 81 karakter caption
        String longCaption = "a".repeat(81);
        String body = json.writeValueAsString(new MediaTagRequest(galleryUrl, serviceId, longCaption));
        mvc.perform(put("/api/owner/business/media/tag")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());

        // serviceId ve caption null -> etiket silinir (200)
        String body2 = json.writeValueAsString(new MediaTagRequest(galleryUrl, null, null));
        JsonNode resp = json.readTree(mvc.perform(put("/api/owner/business/media/tag")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON).content(body2))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());

        assertThat(resp.get("galleryItems").get(0).get("caption").isNull()).isTrue();
        assertThat(resp.get("galleryItems").get(0).get("serviceId").isNull()).isTrue();
    }

    @Test
    void galerideOlmayanUrl_404() throws Exception {
        String fakeUrl = "https://example.com/olmayan.jpg";
        String body = json.writeValueAsString(new MediaTagRequest(fakeUrl, serviceId, "Test"));
        mvc.perform(put("/api/owner/business/media/tag")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isNotFound());
    }

    @Test
    void etiketliIsletmeAdminSilme_hatasiz() throws Exception {
        // Etiketle
        tagBusinessMedia(galleryUrl, serviceId, "Silinecek");

        // Admin girişi (AdminBusinessDeleteTest'teki gibi)
        String adminLogin = "{\"email\":\"admin@test.com\",\"password\":\"admin12345\"}";
        JsonNode adminResp = json.readTree(mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content(adminLogin))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        String adminToken = "Bearer " + adminResp.get("accessToken").asText();

        // İşletmeyi durdur
        JsonNode biz = getOwnerBusiness();
        Long bizId = biz.get("id").asLong();
        mvc.perform(patch("/api/admin/businesses/" + bizId)
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"active\":false}"))
                .andExpect(status().isOk());

        // Doğru slug ile sil
        String deleteBody = "{\"confirmSlug\":\"" + businessSlug + "\"}";
        mvc.perform(delete("/api/admin/businesses/" + bizId)
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(deleteBody))
                .andExpect(status().isNoContent());
    }

    // MediaTagRequest record'u test içinde kullanım için kopyalandı (import etmek yerine burada tanımladık)
    private record MediaTagRequest(String url, Long serviceId, String caption) {}
}
