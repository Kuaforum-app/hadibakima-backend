package com.bunyaminbanazili.berberrandevusistemi;

import com.bunyaminbanazili.berberrandevusistemi.social.JwksKeySource;
import com.bunyaminbanazili.berberrandevusistemi.social.SocialTestTokens;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Google / Apple hesap silme ve hesap ele geçirme güvenlik testleri. */
@SpringBootTest
@AutoConfigureMockMvc
class SocialAccountSecurityTest {

    @TestConfiguration
    static class Keys {
        @Bean
        @Primary
        JwksKeySource testJwks() {
            return SocialTestTokens.keySource();
        }
    }

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;

    private static String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    private ResultActions postJson(String url, Map<String, ?> body) throws Exception {
        return mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private ResultActions deleteAccount(String accessToken, Map<String, ?> body) throws Exception {
        return mvc.perform(post("/api/panel/me/delete-account").header("Authorization", "Bearer " + accessToken)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private JsonNode body(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private ResultActions socialRegister(String provider, String idToken) throws Exception {
        return postJson("/api/auth/social/register", Map.of("provider", provider, "idToken", idToken,
                "businessName", "Sosyal Berber", "fullName", "Veli Usta", "phoneNumber", "05391112244"));
    }

    @Test
    void googleIleKaydolanSahipKimlikJetonuylaHesabiniSiler() throws Exception {
        String email = unique("g") + "@ornek.com";
        String sub = unique("sub");

        // Google ile kayıt
        JsonNode reg = body(socialRegister("GOOGLE", SocialTestTokens.google(sub, email)).andExpect(status().isCreated()));
        String accessToken = reg.get("accessToken").asText();
        long staffId = reg.get("staffId").asLong();

        // Aynı subject ile yeni jeton üretip hesap sil
        String newIdToken = SocialTestTokens.google(sub, email);
        deleteAccount(accessToken, Map.of("provider", "GOOGLE", "idToken", newIdToken))
                .andExpect(status().isNoContent());

        // Hesap silinmiş olmalı - panel/me 401 dönmeli
        mvc.perform(get("/api/panel/me").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void appleIleKaydolanSahipAuthorizationCodeIleHesabiniSiler() throws Exception {
        String email = unique("a") + "@privaterelay.appleid.com";
        String sub = unique("apple-sub");

        JsonNode reg = body(postJson("/api/auth/social/register", Map.of(
                "provider", "APPLE",
                "idToken", SocialTestTokens.apple(sub, email),
                "authorizationCode", "apple-auth-code-reg",
                "businessName", "Apple Salon",
                "fullName", "Can Usta",
                "phoneNumber", "05391112299"
        )).andExpect(status().isCreated()));
        String accessToken = reg.get("accessToken").asText();

        deleteAccount(accessToken, Map.of(
                "provider", "APPLE",
                "idToken", SocialTestTokens.apple(sub, email),
                "authorizationCode", "apple-auth-code-del"
        )).andExpect(status().isNoContent());

        mvc.perform(get("/api/panel/me").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void baskaGoogleHesabininJetonuyla400() throws Exception {
        String email = unique("g") + "@ornek.com";
        String sub = unique("sub");

        // Google ile kayıt
        JsonNode reg = body(socialRegister("GOOGLE", SocialTestTokens.google(sub, email)).andExpect(status().isCreated()));
        String accessToken = reg.get("accessToken").asText();

        // Farklı subject'li jetonla silme dene
        String otherSub = unique("other-sub");
        String otherIdToken = SocialTestTokens.google(otherSub, email);
        deleteAccount(accessToken, Map.of("provider", "GOOGLE", "idToken", otherIdToken))
                .andExpect(status().isBadRequest());

        // Hesap hala aktif olmalı
        mvc.perform(get("/api/panel/me").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk());
    }

    @Test
    void sifreVeJetonYoksa400() throws Exception {
        String email = unique("g") + "@ornek.com";
        String sub = unique("sub");

        // Google ile kayıt
        JsonNode reg = body(socialRegister("GOOGLE", SocialTestTokens.google(sub, email)).andExpect(status().isCreated()));
        String accessToken = reg.get("accessToken").asText();

        // Boş gövde ile silme dene
        deleteAccount(accessToken, Map.of())
                .andExpect(status().isBadRequest());

        // Hesap hala aktif olmalı
        mvc.perform(get("/api/panel/me").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk());
    }

    @Test
    void dogrulanmamisHesabaGoogleBaglanincaEskiSifreVeJetonGecersiz() throws Exception {
        String email = unique("p") + "@ornek.com";

        // 1. E-posta + şifre ile işletme hesabı aç
        JsonNode reg = body(postJson("/api/auth/register-business", Map.of(
                "businessName", "Şifreli Berber",
                "fullName", "Ayşe Usta",
                "email", email,
                "password", "guclu-sifre-1x7",
                "phoneNumber", "05391112255"
        )).andExpect(status().isCreated()));
        String oldAccessToken = reg.get("accessToken").asText();
        long staffId = reg.get("staffId").asLong();

        // Jetonlar saniye hassasiyetinde imzalanır; eski jeton ile Google girişi arasına 1.1 sn bekle
        Thread.sleep(1100);

        // 2. Aynı e-postayla Google jetonu üretip social login yap (hesabı bağla)
        String sub = unique("sub");
        String googleIdToken = SocialTestTokens.google(sub, email);
        JsonNode linked = body(postJson("/api/auth/social", Map.of("provider", "GOOGLE", "idToken", googleIdToken))
                .andExpect(status().isOk()));
        assertThat(linked.get("registrationRequired").asBoolean()).isFalse();
        assertThat(linked.get("session").get("staffId").asLong()).isEqualTo(staffId);
        assertThat(linked.get("session").get("emailVerified").asBoolean()).isTrue();

        // 3. Eski şifreyle giriş artık çalışmamalı (4xx)
        postJson("/api/auth/login", Map.of("email", email, "password", "guclu-sifre-1x7"))
                .andExpect(status().is4xxClientError());

        // 4. Eski accessToken ile panel/me 401 olmalı
        mvc.perform(get("/api/panel/me").header("Authorization", "Bearer " + oldAccessToken))
                .andExpect(status().isUnauthorized());
    }
}
