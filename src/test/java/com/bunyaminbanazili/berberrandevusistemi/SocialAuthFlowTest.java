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

/** Google / Apple ile giriş ve kayıt uçtan uca (sağlayıcı anahtarı yerel test anahtarıyla değiştirilir). */
@SpringBootTest
@AutoConfigureMockMvc
class SocialAuthFlowTest {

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

    private JsonNode body(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private ResultActions socialRegister(String provider, String idToken) throws Exception {
        return postJson("/api/auth/social/register", Map.of("provider", provider, "idToken", idToken,
                "businessName", "Sosyal Berber", "fullName", "Veli Usta", "phoneNumber", "05391112244"));
    }

    @Test
    void hesap_yoksa_kayit_istenir_kayittan_sonra_ayni_hesapla_giris() throws Exception {
        String email = unique("g") + "@ornek.com";
        String sub = unique("sub");

        JsonNode first = body(postJson("/api/auth/social", Map.of("provider", "GOOGLE", "idToken", SocialTestTokens.google(sub, email)))
                .andExpect(status().isOk()));
        assertThat(first.get("registrationRequired").asBoolean()).isTrue();
        assertThat(first.get("email").asText()).isEqualTo(email);
        assertThat(first.get("session").isNull()).isTrue();

        JsonNode reg = body(socialRegister("GOOGLE", SocialTestTokens.google(sub, email)).andExpect(status().isCreated()));
        assertThat(reg.get("accessToken").asText()).isNotBlank();
        assertThat(reg.get("emailVerified").asBoolean()).isTrue();
        assertThat(reg.get("role").asText()).isEqualTo("OWNER");
        long staffId = reg.get("staffId").asLong();

        // Jeton panelde çalışır
        mvc.perform(get("/api/panel/me").header("Authorization", "Bearer " + reg.get("accessToken").asText()))
                .andExpect(status().isOk());

        JsonNode login = body(postJson("/api/auth/social", Map.of("provider", "GOOGLE", "idToken", SocialTestTokens.google(sub, email)))
                .andExpect(status().isOk()));
        assertThat(login.get("registrationRequired").asBoolean()).isFalse();
        assertThat(login.get("session").get("staffId").asLong()).isEqualTo(staffId);
        assertThat(login.get("session").get("refreshToken").asText()).isNotBlank();

        // Aynı Google hesabıyla ikinci kayıt reddedilir
        socialRegister("GOOGLE", SocialTestTokens.google(sub, email)).andExpect(status().isConflict());
    }

    @Test
    void sifreli_hesap_ayni_epostayla_google_a_baglanir_baska_google_hesabi_devralamaz() throws Exception {
        String email = unique("p") + "@ornek.com";
        JsonNode reg = body(postJson("/api/auth/register-business", Map.of("businessName", "Şifreli Berber", "fullName", "Ayşe Usta",
                "email", email, "password", "guclu-sifre-1x7", "phoneNumber", "05391112255")).andExpect(status().isCreated()));
        long staffId = reg.get("staffId").asLong();

        String sub = unique("sub");
        JsonNode linked = body(postJson("/api/auth/social", Map.of("provider", "GOOGLE", "idToken", SocialTestTokens.google(sub, email)))
                .andExpect(status().isOk()));
        assertThat(linked.get("registrationRequired").asBoolean()).isFalse();
        assertThat(linked.get("session").get("staffId").asLong()).isEqualTo(staffId);
        assertThat(linked.get("session").get("emailVerified").asBoolean()).isTrue();

        // Aynı e-postayı taşıyan BAŞKA bir Google hesabı (farklı sub) bağlı hesabı devralamaz
        postJson("/api/auth/social", Map.of("provider", "GOOGLE", "idToken", SocialTestTokens.google(unique("sub"), email)))
                .andExpect(status().isBadRequest());

        // Hesap e-postası doğrulanmamıştı: bağlanınca eski şifre geçersiz olur (hesabı önceden ele geçirme engeli)
        postJson("/api/auth/login", Map.of("email", email, "password", "guclu-sifre-1x7")).andExpect(status().is4xxClientError());
    }

    @Test
    void apple_ile_kayit_ve_giris() throws Exception {
        String email = unique("a") + "@privaterelay.appleid.com";
        String sub = unique("apple");
        socialRegister("APPLE", SocialTestTokens.apple(sub, email)).andExpect(status().isCreated());
        JsonNode login = body(postJson("/api/auth/social", Map.of("provider", "APPLE", "idToken", SocialTestTokens.apple(sub, email)))
                .andExpect(status().isOk()));
        assertThat(login.get("registrationRequired").asBoolean()).isFalse();
    }

    @Test
    void yonetici_epostasiyla_kayit_olunamaz_ve_yonetici_jetonu_verilmez() throws Exception {
        String adminSub = unique("sub");
        JsonNode r = body(postJson("/api/auth/social", Map.of("provider", "GOOGLE", "idToken", SocialTestTokens.google(adminSub, "admin@test.com")))
                .andExpect(status().isOk()));
        assertThat(r.get("registrationRequired").asBoolean()).isTrue();
        socialRegister("GOOGLE", SocialTestTokens.google(adminSub, "admin@test.com")).andExpect(status().isConflict());
    }

    @Test
    void gecersiz_jeton_ve_eksik_alan_400() throws Exception {
        postJson("/api/auth/social", Map.of("provider", "GOOGLE", "idToken", "bozuk")).andExpect(status().isBadRequest());
        postJson("/api/auth/social", Map.of("idToken", "bozuk")).andExpect(status().isBadRequest());
        postJson("/api/auth/social/register", Map.of("provider", "GOOGLE", "idToken", SocialTestTokens.google(unique("s"), unique("x") + "@ornek.com")))
                .andExpect(status().isBadRequest());
    }
}
