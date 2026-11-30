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

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * İşletme başına depolama kotası testi.
 * app.upload-quota-mb=1 (1 MB) ile iki 600 KB dosya yüklenmeye çalışılır;
 * ikincisi 400 ve "depolama alanı doldu" mesajı ile reddedilmeli.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties",
        properties = {"app.email-verification-required=false", "app.upload-quota-mb=1"})
class UploadQuotaTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;

    String email;
    String accessToken;
    Long businessId;

    @BeforeEach
    void setup() throws Exception {
        email = "quota" + System.nanoTime() + "@test.com";
        String body = "{\"businessName\":\"Quota Salon\",\"fullName\":\"Quota Sahibi\",\"email\":\"" + email
                + "\",\"password\":\"guclu-sifre-1x7\",\"phoneNumber\":\"05391112277\"}";
        String resp = mvc.perform(post("/api/auth/register-business")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        JsonNode r = json.readTree(resp);
        accessToken = r.get("accessToken").asText();
        businessId = r.get("businessId").asLong();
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
    void ikiYuzdeAltiYuzKbYuklemeIkinciReddedilir() throws Exception {
        // 600 KB = 600 * 1024 = 614400 bayt
        int size = 600 * 1024;
        byte[] content = jpegBytes(size);

        MockMultipartFile first = new MockMultipartFile("file", "a.jpg", "image/jpeg", content);
        mvc.perform(multipart("/api/panel/uploads").file(first)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk());

        MockMultipartFile second = new MockMultipartFile("file", "b.jpg", "image/jpeg", content);
        mvc.perform(multipart("/api/panel/uploads").file(second)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("depolama alanı doldu")));
    }
}
