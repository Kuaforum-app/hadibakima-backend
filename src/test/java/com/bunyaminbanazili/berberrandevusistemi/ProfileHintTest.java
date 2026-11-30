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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Profil tamamlama kartı kapatma: hesapta saklanır, diğer cihazlarda da kapalı görünür.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties",
        properties = {"app.email-verification-required=false"})
class ProfileHintTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;

    String email;
    String accessToken;
    String refreshToken;

    @BeforeEach
    void setup() throws Exception {
        email = "profil" + System.nanoTime() + "@test.com";
        String body = "{\"businessName\":\"Profil Salon\",\"fullName\":\"Profil Sahibi\",\"email\":\"" + email
                + "\",\"password\":\"guclu-sifre-1x7\",\"phoneNumber\":\"05391112266\"}";
        mvc.perform(post("/api/auth/register-business").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
    }

    private JsonNode login(String password) throws Exception {
        return json.readTree(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private void dismiss(String token, int expectedStatus) throws Exception {
        mvc.perform(post("/api/owner/profile-hint/dismiss")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().is(expectedStatus));
    }

    @Test
    void yeniSahipLoginYanitiProfileHintDismissedFalse() throws Exception {
        JsonNode r = login("guclu-sifre-1x7");
        assertThat(r.get("profileHintDismissed").asBoolean()).isFalse();
        accessToken = r.get("accessToken").asText();
        refreshToken = r.get("refreshToken").asText();
    }

    @Test
    void dismissIleKapatilincaLoginVeRefreshTrueDoner() throws Exception {
        JsonNode r = login("guclu-sifre-1x7");
        accessToken = r.get("accessToken").asText();
        refreshToken = r.get("refreshToken").asText();

        // İlk kapatma
        dismiss(accessToken, 204);
        // İkinci çağrı da 204 (idempotent)
        dismiss(accessToken, 204);

        // Tekrar login -> true
        JsonNode r2 = login("guclu-sifre-1x7");
        assertThat(r2.get("profileHintDismissed").asBoolean()).isTrue();

        // Refresh token ile de true gelmeli
        String refreshBody = "{\"refreshToken\":\"" + refreshToken + "\"}";
        JsonNode r3 = json.readTree(mvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content(refreshBody))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(r3.get("profileHintDismissed").asBoolean()).isTrue();
    }

    @Test
    void jetsizDismiss4xxDoner() throws Exception {
        mvc.perform(post("/api/owner/profile-hint/dismiss"))
                .andExpect(status().is4xxClientError());
    }
}
