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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Yönetici işletme silme uç testleri.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {"app.email-verification-required=false"})
class AdminBusinessDeleteTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    String adminToken;
    String ownerToken;
    Long businessId;
    String businessSlug;
    String ownerEmail;

    @BeforeEach
    void setup() throws Exception {
        // Yönetici girişi
        String loginBody = String.format("{\"email\":\"%s\",\"password\":\"%s\"}", "admin@test.com", "admin12345");
        JsonNode loginResp = read(mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content(loginBody))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        adminToken = "Bearer " + loginResp.get("accessToken").asText();

        // İşletme oluştur
        String uniqueEmail = "delete" + System.nanoTime() + "@test.com";
        ownerEmail = uniqueEmail;
        String createBody = String.format(
                "{\"businessName\":\"Silinecek Kuafor\",\"ownerFullName\":\"Ali Usta\",\"ownerEmail\":\"%s\",\"ownerPassword\":\"guclu-sifre-1x7\",\"ownerPhone\":\"05391112244\",\"subscriptionYears\":1}",
                uniqueEmail
        );
        JsonNode createResp = read(mvc.perform(post("/api/admin/businesses")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(createBody))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        businessId = createResp.get("id").asLong();
        businessSlug = createResp.get("slug").asText();

        // İşletme sahibi girişi
        String ownerLogin = String.format("{\"email\":\"%s\",\"password\":\"guclu-sifre-1x7\"}", uniqueEmail);
        JsonNode ownerLoginResp = read(mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content(ownerLogin))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        ownerToken = "Bearer " + ownerLoginResp.get("accessToken").asText();
    }

    @Test
    void delete_activeBusiness_returns400() throws Exception {
        String requestBody = String.format("{\"confirmSlug\":\"%s\"}", businessSlug);
        mvc.perform(delete("/api/admin/businesses/" + businessId)
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(requestBody))
                .andExpect(status().isBadRequest());
    }

    @Test
    void delete_wrongSlug_returns400() throws Exception {
        // Önce işletmeyi durdur
        String patchBody = "{\"active\":false}";
        mvc.perform(patch("/api/admin/businesses/" + businessId)
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(patchBody))
                .andExpect(status().isOk());

        // Yanlış slug ile silme dene
        String requestBody = "{\"confirmSlug\":\"yanlis-slug\"}";
        mvc.perform(delete("/api/admin/businesses/" + businessId)
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(requestBody))
                .andExpect(status().isBadRequest());
    }

    @Test
    void delete_nonAdmin_returns403() throws Exception {
        // İşletme sahibi token ile silme dene
        String requestBody = String.format("{\"confirmSlug\":\"%s\"}", businessSlug);
        mvc.perform(delete("/api/admin/businesses/" + businessId)
                        .header("Authorization", ownerToken)
                        .contentType(MediaType.APPLICATION_JSON).content(requestBody))
                .andExpect(status().isForbidden());
    }

    @Test
    void delete_stoppedBusinessWithCorrectSlug_returns204_andRemovesFromList_andOwnerCannotLogin_andAuditExists() throws Exception {
        // Önce işletmeyi durdur
        String patchBody = "{\"active\":false}";
        mvc.perform(patch("/api/admin/businesses/" + businessId)
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(patchBody))
                .andExpect(status().isOk());

        // Doğru slug ile sil
        String requestBody = String.format("{\"confirmSlug\":\"%s\"}", businessSlug);
        mvc.perform(delete("/api/admin/businesses/" + businessId)
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(requestBody))
                .andExpect(status().isNoContent());

        // Listeleme: işletme artık yok
        JsonNode businesses = read(mvc.perform(get("/api/admin/businesses")
                        .header("Authorization", adminToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        boolean found = false;
        for (JsonNode b : businesses) {
            if (b.get("id").asLong() == businessId) {
                found = true;
                break;
            }
        }
        assertThat(found).isFalse();

        // Sahip artık giriş yapamaz
        mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"email\":\"%s\",\"password\":\"guclu-sifre-1x7\"}", ownerEmail)))
                .andExpect(status().is4xxClientError());

        // Audit logunda DELETE kaydı var
        JsonNode audit = read(mvc.perform(get("/api/admin/audit")
                        .header("Authorization", adminToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        boolean hasDelete = false;
        for (JsonNode a : audit) {
            if ("DELETE".equals(a.get("action").asText()) && a.get("businessId").asLong() == businessId) {
                hasDelete = true;
                break;
            }
        }
        assertThat(hasDelete).isTrue();
    }

    @Test
    void delete_nonExistentId_returns404() throws Exception {
        String requestBody = "{\"confirmSlug\":\"olmayan\"}";
        mvc.perform(delete("/api/admin/businesses/999999")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(requestBody))
                .andExpect(status().isNotFound());
    }

    private JsonNode read(String body) throws Exception {
        return json.readTree(body);
    }
}
