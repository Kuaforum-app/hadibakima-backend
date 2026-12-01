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

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Hizmet fotoğrafı (imageUrl) entegrasyon testi.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties", properties = "app.email-verification-required=false")
class ServiceImageTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;

    String email;
    String accessToken;
    Long businessId;
    String uploadedUrl;

    @BeforeEach
    void setup() throws Exception {
        email = "svcimg" + System.nanoTime() + "@test.com";
        String body = "{\"businessName\":\"SvcImg Salon\",\"fullName\":\"SvcImg Sahibi\",\"email\":\"" + email
                + "\",\"password\":\"guclu-sifre-1x7\",\"phoneNumber\":\"05391112277\"}";
        String resp = mvc.perform(post("/api/auth/register-business")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        JsonNode r = json.readTree(resp);
        accessToken = r.get("accessToken").asText();
        businessId = r.get("businessId").asLong();

        // Upload a JPEG to get a valid URL
        byte[] content = jpegBytes(10 * 1024); // 10 KB
        MockMultipartFile file = new MockMultipartFile("file", "test.jpg", "image/jpeg", content);
        String uploadResp = mvc.perform(multipart("/api/panel/uploads").file(file)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode uploadJson = json.readTree(uploadResp);
        uploadedUrl = uploadJson.get("url").asText();
    }

    /** JPEG magic bytes (FF D8 FF E0) ile başlayan, geri kalanı 0 dolgulu bir bayt dizisi üretir. */
    private static byte[] jpegBytes(int size) {
        byte[] b = new byte[size];
        b[0] = (byte) 0xFF;
        b[1] = (byte) 0xD8;
        b[2] = (byte) 0xFF;
        b[3] = (byte) 0xE0;
        // geri kalan 0
        return b;
    }

    @Test
    void createService_withImageUrl_works() throws Exception {
        // Create service without imageUrl first
        String createBody = "{\"name\":\"Foto Hizmet\",\"price\":100}";
        String createResp = mvc.perform(post("/api/owner/services")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        JsonNode created = json.readTree(createResp);
        Long serviceId = created.get("id").asLong();

        // Update with own uploaded URL
        String updateBody = "{\"name\":\"Foto Hizmet\",\"price\":100,\"imageUrl\":\"" + uploadedUrl + "\"}";
        mvc.perform(put("/api/owner/services/" + serviceId)
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.imageUrl").value(uploadedUrl));

        // List services and check imageUrl
        mvc.perform(get("/api/owner/services")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id==" + serviceId + ")].imageUrl").value(hasItem(uploadedUrl)));
    }

    @Test
    void updateService_withOtherBusinessImageUrl_returns400() throws Exception {
        // Create service
        String createBody = "{\"name\":\"Foto Hizmet\",\"price\":100}";
        String createResp = mvc.perform(post("/api/owner/services")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        JsonNode created = json.readTree(createResp);
        Long serviceId = created.get("id").asLong();

        // Try to set imageUrl from another business (businessId 999999)
        String otherUrl = "/uploads/999999/abc.jpg";
        String updateBody = "{\"name\":\"Foto Hizmet\",\"price\":100,\"imageUrl\":\"" + otherUrl + "\"}";
        mvc.perform(put("/api/owner/services/" + serviceId)
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isBadRequest());
    }

    @Test
    void updateService_withExternalUrl_returns400() throws Exception {
        // Create service
        String createBody = "{\"name\":\"Foto Hizmet\",\"price\":100}";
        String createResp = mvc.perform(post("/api/owner/services")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        JsonNode created = json.readTree(createResp);
        Long serviceId = created.get("id").asLong();

        // Try to set external URL
        String externalUrl = "https://evil.com/a.jpg";
        String updateBody = "{\"name\":\"Foto Hizmet\",\"price\":100,\"imageUrl\":\"" + externalUrl + "\"}";
        mvc.perform(put("/api/owner/services/" + serviceId)
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isBadRequest());
    }

    @Test
    void updateService_withoutImageUrl_keepsExisting() throws Exception {
        // Create service with imageUrl
        String createBody = "{\"name\":\"Foto Hizmet\",\"price\":100,\"imageUrl\":\"" + uploadedUrl + "\"}";
        String createResp = mvc.perform(post("/api/owner/services")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        JsonNode created = json.readTree(createResp);
        Long serviceId = created.get("id").asLong();

        // Update without sending imageUrl (only name and price)
        String updateBody = "{\"name\":\"Foto Hizmet Güncellendi\",\"price\":150}";
        mvc.perform(put("/api/owner/services/" + serviceId)
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.imageUrl").value(uploadedUrl));
    }

    @Test
    void updateService_withEmptyImageUrl_clears() throws Exception {
        // Create service with imageUrl
        String createBody = "{\"name\":\"Foto Hizmet\",\"price\":100,\"imageUrl\":\"" + uploadedUrl + "\"}";
        String createResp = mvc.perform(post("/api/owner/services")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        JsonNode created = json.readTree(createResp);
        Long serviceId = created.get("id").asLong();

        // Update with empty string imageUrl
        String updateBody = "{\"name\":\"Foto Hizmet\",\"price\":100,\"imageUrl\":\"\"}";
        mvc.perform(put("/api/owner/services/" + serviceId)
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.imageUrl").value(nullValue()));
    }
}
