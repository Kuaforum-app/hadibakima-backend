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

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * StaffService.updateMe (PUT /api/panel/me) doğrulama testleri.
 * EmailVerificationOffTest yapılandırmasını kullanır (e-posta doğrulaması kapalı).
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties",
        properties = "app.email-verification-required=false")
class StaffProfileValidationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    private String ownerToken;
    private Long businessId;
    private String initialAvatarUrl;
    private List<String> initialPortfolioImages;
    private List<String> initialCertificates;

    @BeforeEach
    void setup() throws Exception {
        String uniqueEmail = "owner-" + System.nanoTime() + "@test.com";
        String registerBody = "{\"businessName\":\"Test İşletme\",\"fullName\":\"Sahip Adı\","
                + "\"email\":\"" + uniqueEmail + "\",\"password\":\"guclu-sifre-1x7\",\"phoneNumber\":\"05391112233\"}";
        JsonNode reg = json.readTree(mvc.perform(post("/api/auth/register-business")
                        .contentType(MediaType.APPLICATION_JSON).content(registerBody))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());

        ownerToken = reg.get("accessToken").asText();
        businessId = reg.get("businessId").asLong();

        // Mevcut profili al (avatarUrl, portfolioImages, certificates başlangıç değerleri için)
        JsonNode me = json.readTree(mvc.perform(get("/api/panel/me")
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());

        initialAvatarUrl = textOrNull(me, "avatarUrl");
        initialPortfolioImages = json.convertValue(me.get("portfolioImages"), json.getTypeFactory().constructCollectionType(List.class, String.class));
        initialCertificates = json.convertValue(me.get("certificates"), json.getTypeFactory().constructCollectionType(List.class, String.class));
    }

    private ResultActions putMe(String token, Map<String, Object> body) throws Exception {
        return mvc.perform(put("/api/panel/me")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)));
    }

    private JsonNode getMe(String token) throws Exception {
        return json.readTree(mvc.perform(get("/api/panel/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    @Test
    void gecerliGuncelleme_adUnvanDeneyimYili_200VeYeniDegerlerDoner() throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("fullName", "Yeni Ad Soyad");
        body.put("title", "Usta Berber");
        body.put("experienceYears", 15);

        putMe(ownerToken, body).andExpect(status().isOk());

        JsonNode me = getMe(ownerToken);
        assertThat(me.get("fullName").asText()).isEqualTo("Yeni Ad Soyad");
        assertThat(me.get("title").asText()).isEqualTo("Usta Berber");
        assertThat(me.get("experienceYears").asInt()).isEqualTo(15);
    }

    @Test
    void avatarUrl_baskaIsletmeYolu_400VeProfilDegismez() throws Exception {
        String foreignUrl = "/uploads/" + (businessId + 1000) + "/a.jpg";

        Map<String, Object> body = new HashMap<>();
        body.put("avatarUrl", foreignUrl);

        putMe(ownerToken, body).andExpect(status().isBadRequest());

        JsonNode me = getMe(ownerToken);
        assertThat(textOrNull(me, "avatarUrl")).isEqualTo(initialAvatarUrl);
    }

    @Test
    void avatarUrl_disiAdres_400VeProfilDegismez() throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("avatarUrl", "https://evil.example/a.jpg");

        putMe(ownerToken, body).andExpect(status().isBadRequest());

        JsonNode me = getMe(ownerToken);
        assertThat(textOrNull(me, "avatarUrl")).isEqualTo(initialAvatarUrl);
    }

    @Test
    void avatarUrl_pathTraversal_400VeProfilDegismez() throws Exception {
        String traversalUrl = "/uploads/" + businessId + "/../9/a.jpg";

        Map<String, Object> body = new HashMap<>();
        body.put("avatarUrl", traversalUrl);

        putMe(ownerToken, body).andExpect(status().isBadRequest());

        JsonNode me = getMe(ownerToken);
        assertThat(textOrNull(me, "avatarUrl")).isEqualTo(initialAvatarUrl);
    }

    @Test
    void portfolioImages_icindeYabanciAdres_400VeProfilDegismez() throws Exception {
        List<String> newPortfolio = new java.util.ArrayList<>(initialPortfolioImages);
        newPortfolio.add("https://evil.example/portfolio.jpg");

        Map<String, Object> body = new HashMap<>();
        body.put("portfolioImages", newPortfolio);

        putMe(ownerToken, body).andExpect(status().isBadRequest());

        JsonNode me = getMe(ownerToken);
        List<String> currentPortfolio = json.convertValue(me.get("portfolioImages"),
                json.getTypeFactory().constructCollectionType(List.class, String.class));
        assertThat(currentPortfolio).isEqualTo(initialPortfolioImages);
    }

    @Test
    void certificates_21Eleman_400_20Eleman_200() throws Exception {
        // 21 eleman -> 400
        List<String> certs21 = new java.util.ArrayList<>();
        for (int i = 0; i < 21; i++) {
            certs21.add("Sertifika " + i);
        }
        Map<String, Object> body21 = new HashMap<>();
        body21.put("certificates", certs21);
        putMe(ownerToken, body21).andExpect(status().isBadRequest());

        // Profil değişmemeli
        JsonNode meAfterFail = getMe(ownerToken);
        List<String> certsAfterFail = json.convertValue(meAfterFail.get("certificates"),
                json.getTypeFactory().constructCollectionType(List.class, String.class));
        assertThat(certsAfterFail).isEqualTo(initialCertificates);

        // 20 eleman -> 200
        List<String> certs20 = new java.util.ArrayList<>();
        for (int i = 0; i < 20; i++) {
            certs20.add("Sertifika " + i);
        }
        Map<String, Object> body20 = new HashMap<>();
        body20.put("certificates", certs20);
        putMe(ownerToken, body20).andExpect(status().isOk());

        JsonNode meAfterSuccess = getMe(ownerToken);
        List<String> certsAfterSuccess = json.convertValue(meAfterSuccess.get("certificates"),
                json.getTypeFactory().constructCollectionType(List.class, String.class));
        assertThat(certsAfterSuccess).hasSize(20);
    }

    @Test
    void certificates_121KarakterliEleman_400_120Karakter_200() throws Exception {
        // 121 karakter -> 400
        String longCert = "a".repeat(121);
        Map<String, Object> bodyLong = new HashMap<>();
        bodyLong.put("certificates", List.of(longCert));
        putMe(ownerToken, bodyLong).andExpect(status().isBadRequest());

        // Profil değişmemeli
        JsonNode meAfterFail = getMe(ownerToken);
        List<String> certsAfterFail = json.convertValue(meAfterFail.get("certificates"),
                json.getTypeFactory().constructCollectionType(List.class, String.class));
        assertThat(certsAfterFail).isEqualTo(initialCertificates);

        // 120 karakter -> 200
        String okCert = "a".repeat(120);
        Map<String, Object> bodyOk = new HashMap<>();
        bodyOk.put("certificates", List.of(okCert));
        putMe(ownerToken, bodyOk).andExpect(status().isOk());

        JsonNode meAfterSuccess = getMe(ownerToken);
        List<String> certsAfterSuccess = json.convertValue(meAfterSuccess.get("certificates"),
                json.getTypeFactory().constructCollectionType(List.class, String.class));
        assertThat(certsAfterSuccess).containsExactly(okCert);
    }

    @Test
    void avatarUrl_bosString_200VeAvatarTemizlenir() throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("avatarUrl", "");

        putMe(ownerToken, body).andExpect(status().isOk());

        JsonNode me = getMe(ownerToken);
        assertThat(textOrNull(me, "avatarUrl")).isNull();
    }

    /** JSON'da alan yoksa ya da null ise Java null; aksi halde metin. */
    private static String textOrNull(JsonNode node, String field) {
        JsonNode v = node.path(field);
        return v.isMissingNode() || v.isNull() ? null : v.asText();
    }
}
