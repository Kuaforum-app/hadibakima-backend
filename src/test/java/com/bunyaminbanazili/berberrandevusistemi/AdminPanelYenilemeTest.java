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

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Panel: denemeyle işletme açma ve işletmenin işlem geçmişi (audit?businessId) testleri.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {"app.email-verification-required=false", "app.trial-days=30"})
class AdminPanelYenilemeTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    String adminToken;

    @BeforeEach
    void setup() throws Exception {
        String loginBody = String.format("{\"email\":\"%s\",\"password\":\"%s\"}", "admin@test.com", "admin12345");
        JsonNode loginResp = read(mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content(loginBody))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        adminToken = "Bearer " + loginResp.get("accessToken").asText();
    }

    @Test
    void trialIleAcilanIsletme_denemeSuresiyleAcilir() throws Exception {
        String uniqueEmail = "deneme" + System.nanoTime() + "@test.com";
        String body = String.format(
                "{\"businessName\":\"Deneme Kuafor\",\"ownerFullName\":\"Deneme Usta\",\"ownerEmail\":\"%s\",\"ownerPassword\":\"guclu-sifre-1x7\",\"ownerPhone\":\"05391112255\",\"trial\":true,\"plan\":\"BASLANGIC\"}",
                uniqueEmail);
        JsonNode created = read(mvc.perform(post("/api/admin/businesses")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());

        assertThat(created.get("trial").asBoolean()).isTrue();
        assertThat(created.get("subscriptionEndsAt").asText())
                .isEqualTo(LocalDate.now().plusDays(30).toString());
        assertThat(created.get("plan").asText()).isEqualTo("BASLANGIC");
        assertThat(created.get("published").asBoolean()).isFalse();
    }

    @Test
    void trialsizAcilanIsletme_birYillikVeYayinda() throws Exception {
        String uniqueEmail = "ucretli" + System.nanoTime() + "@test.com";
        String body = String.format(
                "{\"businessName\":\"Ucretli Kuafor\",\"ownerFullName\":\"Ucretli Usta\",\"ownerEmail\":\"%s\",\"ownerPassword\":\"guclu-sifre-1x7\",\"ownerPhone\":\"05391112266\",\"subscriptionYears\":1}",
                uniqueEmail);
        JsonNode created = read(mvc.perform(post("/api/admin/businesses")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());

        assertThat(created.get("trial").asBoolean()).isFalse();
        assertThat(created.get("subscriptionEndsAt").asText())
                .isEqualTo(LocalDate.now().plusYears(1).toString());
        assertThat(created.get("published").asBoolean()).isTrue();
    }

    @Test
    void audit_businessIdIleYalnizOIsletmeyiDoner() throws Exception {
        Long firstId = createBusiness("Ilk Kuafor", "ilk" + System.nanoTime() + "@test.com");
        createBusiness("Ikinci Kuafor", "ikinci" + System.nanoTime() + "@test.com");

        JsonNode logs = read(mvc.perform(get("/api/admin/audit")
                        .param("businessId", firstId.toString())
                        .header("Authorization", adminToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());

        assertThat(logs.size()).isGreaterThan(0);
        for (JsonNode log : logs) {
            assertThat(log.get("businessId").asLong()).isEqualTo(firstId.longValue());
        }
    }

    @Test
    void audit_yetkisizIstek_reddedilir() throws Exception {
        int status = mvc.perform(get("/api/admin/audit").param("businessId", "1"))
                .andReturn().getResponse().getStatus();
        assertThat(status).isIn(401, 403);
    }

    private Long createBusiness(String name, String email) throws Exception {
        String body = String.format(
                "{\"businessName\":\"%s\",\"ownerFullName\":\"Usta\",\"ownerEmail\":\"%s\",\"ownerPassword\":\"guclu-sifre-1x7\",\"ownerPhone\":\"05391112277\",\"subscriptionYears\":1}",
                name, email);
        JsonNode created = read(mvc.perform(post("/api/admin/businesses")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        return created.get("id").asLong();
    }

    private JsonNode read(String body) throws Exception {
        return json.readTree(body);
    }
}
