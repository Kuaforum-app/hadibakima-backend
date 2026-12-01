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
 * Medya temizleme testleri: listeden çıkarılan dosyaların diskten silindiğini doğrular (KVKK).
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties",
        properties = {"app.email-verification-required=false"})
class MediaCleanupTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;

    String email;
    String accessToken;

    @BeforeEach
    void setup() throws Exception {
        email = "media" + System.nanoTime() + "@test.com";
        String body = "{\"businessName\":\"Media Salon\",\"fullName\":\"Media Sahibi\",\"email\":\"" + email
                + "\",\"password\":\"guclu-sifre-1x7\",\"phoneNumber\":\"05391112266\"}";
        mvc.perform(post("/api/auth/register-business").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
    }

    private JsonNode login(String password) throws Exception {
        return json.readTree(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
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
        // FF D8 FF E0 ile başlayan geçerli JPEG başlığı + 2000 bayt dolgu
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

    private void assertFileAccessible(String url, int expectedStatus, String token) throws Exception {
        mvc.perform(get(url).header("Authorization", "Bearer " + token))
                .andExpect(status().is(expectedStatus));
    }

    @Test
    void galeriGuncellemeKullanilmayanFotoSilinir() throws Exception {
        JsonNode r = login("guclu-sifre-1x7");
        accessToken = r.get("accessToken").asText();

        // 2 fotoğraf yükle
        byte[] img = validJpeg();
        String resp1 = uploadFile("/api/owner/business/media", "files", img, "a.jpg", accessToken);
        String resp2 = uploadFile("/api/owner/business/media", "files", img, "b.jpg", accessToken);

        // Galeri URL'lerini al
        JsonNode business1 = json.readTree(resp2);
        JsonNode gallery1 = business1.get("galleryImages");
        String url1 = gallery1.get(0).asText();
        String url2 = gallery1.get(1).asText();

        // Sadece url1'i galeri bırak
        String putBody = "{\"galleryImages\":[\"" + url1 + "\"]}";
        mvc.perform(put("/api/owner/business").contentType(MediaType.APPLICATION_JSON)
                        .header("Authorization", "Bearer " + accessToken)
                        .content(putBody))
                .andExpect(status().isOk());

        // url2 silinmiş olmalı (404), url1 erişilebilir (200)
        assertFileAccessible(url2, 404, accessToken);
        assertFileAccessible(url1, 200, accessToken);
    }

    @Test
    void avatarDegistirmeSonraGaleriBosaltmaAvatarKorunur() throws Exception {
        JsonNode r = login("guclu-sifre-1x7");
        accessToken = r.get("accessToken").asText();

        // 1 fotoğraf yükle
        byte[] img = validJpeg();
        String resp = uploadFile("/api/owner/business/media", "files", img, "a.jpg", accessToken);
        JsonNode business = json.readTree(resp);
        String url = business.get("galleryImages").get(0).asText();

        // Avatar yap
        String putAvatar = "{\"avatarUrl\":\"" + url + "\"}";
        mvc.perform(put("/api/owner/business").contentType(MediaType.APPLICATION_JSON)
                        .header("Authorization", "Bearer " + accessToken)
                        .content(putAvatar))
                .andExpect(status().isOk());

        // Galeriyi boşalt
        String putGallery = "{\"galleryImages\":[]}";
        mvc.perform(put("/api/owner/business").contentType(MediaType.APPLICATION_JSON)
                        .header("Authorization", "Bearer " + accessToken)
                        .content(putGallery))
                .andExpect(status().isOk());

        // url hala avatar olduğu için erişilebilir olmalı
        assertFileAccessible(url, 200, accessToken);
    }

    @Test
    void personelPortfolyoSilmeDosyaSilinir() throws Exception {
        JsonNode r = login("guclu-sifre-1x7");
        accessToken = r.get("accessToken").asText();

        // Personel portfolyoya 1 fotoğraf yükle
        byte[] img = validJpeg();
        MockMultipartFile file = new MockMultipartFile("files", "a.jpg", MediaType.IMAGE_JPEG_VALUE, img);
        MvcResult result = mvc.perform(multipart("/api/panel/me/portfolio").file(file)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk()).andReturn();
        JsonNode staff = json.readTree(result.getResponse().getContentAsString());
        String url = staff.get("portfolioImages").get(0).asText();

        // Portfolyodan sil
        mvc.perform(delete("/api/panel/me/portfolio").param("url", url)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk());

        // Dosya silinmiş olmalı (404)
        assertFileAccessible(url, 404, accessToken);
    }
}
