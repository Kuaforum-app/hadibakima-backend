package com.bunyaminbanazili.berberrandevusistemi;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** E-posta doğrulaması kapalıyken (şu anki varsayılan) kayıt olan işletme hemen yayında olur, kod istenmez. */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties",
        properties = "app.email-verification-required=false")
class EmailVerificationOffTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Test
    void registeredBusinessIsVerifiedAndPublishedImmediately() throws Exception {
        String body = "{\"businessName\":\"Kapali Dogrulama\",\"fullName\":\"Ali Veli\",\"email\":\"ali@kapali.com\","
                + "\"password\":\"kapali-sifre-1\",\"phoneNumber\":\"05391112244\"}";
        JsonNode reg = json.readTree(mvc.perform(post("/api/auth/register-business")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        assertThat(reg.get("emailVerified").asBoolean()).isTrue();
        assertThat(reg.get("businessPublished").asBoolean()).isTrue();

        mvc.perform(get("/api/public/businesses/" + reg.get("businessSlug").asText())).andExpect(status().isOk());
        // Doğrulanacak bir şey kalmadığı için yeni kod istenemez
        mvc.perform(post("/api/auth/resend-verification")
                        .header("Authorization", "Bearer " + reg.get("accessToken").asText()))
                .andExpect(status().isBadRequest());
    }
}
