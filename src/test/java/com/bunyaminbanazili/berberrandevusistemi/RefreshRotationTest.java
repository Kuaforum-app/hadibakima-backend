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
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** G-03: yenileme jetonu döndürme — her jeton bir kez, tekrar kullanımda zincir iptal, çıkışta zincir iptal. */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties", properties = "app.email-verification-required=false")
class RefreshRotationTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;

    String refresh;

    @BeforeEach
    void setup() throws Exception {
        String email = "rot" + System.nanoTime() + "@test.com";
        String body = "{\"businessName\":\"Rot Salon\",\"fullName\":\"Rot Sahibi\",\"email\":\"" + email
                + "\",\"password\":\"guclu-sifre-1x7\",\"phoneNumber\":\"05391112288\"}";
        JsonNode r = json.readTree(mvc.perform(post("/api/auth/register-business")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());
        refresh = r.get("refreshToken").asText();
    }

    private ResultActions call(String path, String token) throws Exception {
        return mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"" + token + "\"}"));
    }

    private String rotate(String token) throws Exception {
        String resp = call("/api/auth/refresh", token).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(resp).get("refreshToken").asText();
    }

    @Test
    void eachTokenWorksOnce_newOneWorks() throws Exception {
        String next = rotate(refresh);
        assertThat(next).isNotEqualTo(refresh);
        call("/api/auth/refresh", refresh).andExpect(status().isBadRequest());
    }

    @Test
    void reuseRevokesWholeChain() throws Exception {
        String next = rotate(refresh);
        call("/api/auth/refresh", refresh).andExpect(status().isBadRequest());
        // Çalınmış sayıldı: aynı zincirin yeni jetonu da artık geçmez
        call("/api/auth/refresh", next).andExpect(status().isBadRequest());
    }

    @Test
    void logoutEndsChain_garbageIsIgnored() throws Exception {
        String next = rotate(refresh);
        call("/api/auth/logout", next).andExpect(status().isNoContent());
        call("/api/auth/refresh", next).andExpect(status().isBadRequest());
        call("/api/auth/logout", "bozuk-jeton").andExpect(status().isNoContent());
    }
}
