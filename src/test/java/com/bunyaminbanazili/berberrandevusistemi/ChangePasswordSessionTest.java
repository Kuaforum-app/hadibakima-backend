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
 * M4: şifre değiştirme diğer cihazlardaki oturumları kapatır, değiştiren cihaz dönen jetonlarla devam eder.
 *
 * <p>Jetonların {@code iat} değeri saniye hassasiyetinde; aynı saniyede verilen eski jeton iptal sayılmaz.
 * Bu yüzden "diğer cihaz" girişinden sonra değiştirmeden önce bir saniyeden fazla beklenir.</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties",
        properties = {"app.email-verification-required=false"})
class ChangePasswordSessionTest {

    private static final String OLD_PASSWORD = "guclu-sifre-1x7";
    private static final String NEW_PASSWORD = "yeni-sifre-9q4w";

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;

    String email;

    @BeforeEach
    void setup() throws Exception {
        email = "degistir" + System.nanoTime() + "@test.com";
        String body = "{\"businessName\":\"Sifre Salon\",\"fullName\":\"Sifre Sahibi\",\"email\":\"" + email
                + "\",\"password\":\"" + OLD_PASSWORD + "\",\"phoneNumber\":\"05391112244\"}";
        mvc.perform(post("/api/auth/register-business").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
    }

    private JsonNode login(String password) throws Exception {
        return json.readTree(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private int me(String accessToken) throws Exception {
        return mvc.perform(get("/api/panel/me").header("Authorization", "Bearer " + accessToken))
                .andReturn().getResponse().getStatus();
    }

    private JsonNode change(String accessToken, String oldPw, String newPw, int expected) throws Exception {
        String resp = mvc.perform(post("/api/auth/change-password").header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"" + oldPw + "\",\"newPassword\":\"" + newPw + "\"}"))
                .andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
        return resp.isBlank() ? null : json.readTree(resp);
    }

    @Test
    void sifreDegisinceBuCihazYeniJetonlaDevamEderDigerCihazDuser() throws Exception {
        JsonNode thisDevice = login(OLD_PASSWORD);
        JsonNode otherDevice = login(OLD_PASSWORD);
        Thread.sleep(1100); // iat saniye hassasiyetinde

        JsonNode r = change(thisDevice.get("accessToken").asText(), OLD_PASSWORD, NEW_PASSWORD, 200);

        // Giriş yanıtıyla aynı biçim
        assertThat(r.get("accessToken").asText()).isNotBlank();
        assertThat(r.get("refreshToken").asText()).isNotBlank();
        assertThat(r.get("role").asText()).isEqualTo(thisDevice.get("role").asText());
        assertThat(r.get("businessSlug").asText()).isEqualTo(thisDevice.get("businessSlug").asText());

        // Bu cihaz dönen jetonla devam eder; eski jetonları (kendi dahil) ve diğer cihaz düşer
        assertThat(me(r.get("accessToken").asText())).isEqualTo(200);
        assertThat(me(otherDevice.get("accessToken").asText())).isEqualTo(401);
        assertThat(me(thisDevice.get("accessToken").asText())).isEqualTo(401);

        // Diğer cihazın yenileme jetonu da geçersiz; yeni yenileme jetonu çalışır
        mvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + otherDevice.get("refreshToken").asText() + "\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + r.get("refreshToken").asText() + "\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void yeniSifreyleGirilirEskiyleGirilemez() throws Exception {
        JsonNode s = login(OLD_PASSWORD);
        change(s.get("accessToken").asText(), OLD_PASSWORD, NEW_PASSWORD, 200);

        login(NEW_PASSWORD);
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + OLD_PASSWORD + "\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void mevcutSifreYanlissaDegismezVeOturumlarAcikKalir() throws Exception {
        JsonNode s = login(OLD_PASSWORD);
        Thread.sleep(1100);

        change(s.get("accessToken").asText(), "yanlis-sifre-1", NEW_PASSWORD, 400);

        assertThat(me(s.get("accessToken").asText())).isEqualTo(200);
        login(OLD_PASSWORD);
    }
}
