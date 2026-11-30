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
 * Yönetici işletme profili düzenleme testleri.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {"app.email-verification-required=false"})
class AdminProfileEditTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    String adminToken;
    String ownerToken;
    Long businessId;

    @BeforeEach
    void setup() throws Exception {
        // Yönetici girişi
        String loginBody = String.format("{\"email\":\"%s\",\"password\":\"%s\"}", "admin@test.com", "admin12345");
        JsonNode loginResp = read(mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content(loginBody))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        adminToken = "Bearer " + loginResp.get("accessToken").asText();

        // İşletme oluştur
        String uniqueEmail = "panel" + System.nanoTime() + "@test.com";
        String createBody = String.format(
                "{\"businessName\":\"Panel Kuafor\",\"ownerFullName\":\"Ali Usta\",\"ownerEmail\":\"%s\",\"ownerPassword\":\"guclu-sifre-1x7\",\"ownerPhone\":\"05391112244\",\"subscriptionYears\":1}",
                uniqueEmail
        );
        JsonNode createResp = read(mvc.perform(post("/api/admin/businesses")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(createBody))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        businessId = createResp.get("id").asLong();

        // Sahip girişi
        String ownerLoginBody = String.format("{\"email\":\"%s\",\"password\":\"%s\"}", uniqueEmail, "guclu-sifre-1x7");
        JsonNode ownerLoginResp = read(mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content(ownerLoginBody))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        ownerToken = "Bearer " + ownerLoginResp.get("accessToken").asText();
    }

    @Test
    void adminGetProfile_returns200_withName() throws Exception {
        JsonNode resp = read(mvc.perform(get("/api/admin/businesses/" + businessId + "/profile")
                        .header("Authorization", adminToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(resp.get("name").asText()).isEqualTo("Panel Kuafor");
    }

    @Test
    void adminUpdateProfile_changesAddressAndHours_auditsAndNotifiesOwner() throws Exception {
        String updateBody = "{\"address\":\"Yeni adres 5\",\"workStartTime\":\"10:00:00\",\"workEndTime\":\"20:00:00\"}";
        JsonNode resp = read(mvc.perform(put("/api/admin/businesses/" + businessId + "/profile")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(updateBody))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(resp.get("address").asText()).isEqualTo("Yeni adres 5");
        assertThat(resp.get("workStartTime").asText()).isEqualTo("10:00:00");
        assertThat(resp.get("workEndTime").asText()).isEqualTo("20:00:00");

        // Audit log kontrolü
        JsonNode audit = read(mvc.perform(get("/api/admin/audit")
                        .header("Authorization", adminToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        boolean hasProfileEdit = false;
        for (JsonNode a : audit) {
            if ("PROFIL_DUZENLENDI".equals(a.get("action").asText())) {
                hasProfileEdit = true;
                break;
            }
        }
        assertThat(hasProfileEdit).isTrue();

        // Sahip bildirimi kontrolü
        JsonNode notifications = read(mvc.perform(get("/api/panel/notifications")
                        .header("Authorization", ownerToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        boolean hasAdminProfileEdit = false;
        for (JsonNode n : notifications) {
            if ("ADMIN_PROFILE_EDIT".equals(n.get("type").asText())) {
                hasAdminProfileEdit = true;
                break;
            }
        }
        assertThat(hasAdminProfileEdit).isTrue();
    }

    @Test
    void ownerCannotAccessAdminProfileEndpoints() throws Exception {
        // GET
        mvc.perform(get("/api/admin/businesses/" + businessId + "/profile")
                        .header("Authorization", ownerToken))
                .andExpect(status().isForbidden());
        // PUT
        String updateBody = "{\"address\":\"Deneme\"}";
        mvc.perform(put("/api/admin/businesses/" + businessId + "/profile")
                        .header("Authorization", ownerToken)
                        .contentType(MediaType.APPLICATION_JSON).content(updateBody))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminUpdateSlug_rejected400_slugUnchanged() throws Exception {
        // Önce mevcut slug'ı al
        JsonNode before = read(mvc.perform(get("/api/admin/businesses/" + businessId + "/profile")
                        .header("Authorization", adminToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        String originalSlug = before.get("slug").asText();

        // Farklı slug gönder
        String updateBody = "{\"slug\":\"baska-ad-123\"}";
        mvc.perform(put("/api/admin/businesses/" + businessId + "/profile")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(updateBody))
                .andExpect(status().isBadRequest());

        // Slug değişmemiş olmalı
        JsonNode after = read(mvc.perform(get("/api/admin/businesses/" + businessId + "/profile")
                        .header("Authorization", adminToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(after.get("slug").asText()).isEqualTo(originalSlug);
    }

    @Test
    void adminGetNonExistentBusiness_returns404() throws Exception {
        mvc.perform(get("/api/admin/businesses/999999/profile")
                        .header("Authorization", adminToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void adminUpdateWithNoChanges_returns200_noNotificationCreated() throws Exception {
        // Yeni bir işletme oluştur (temiz)
        String uniqueEmail = "clean" + System.nanoTime() + "@test.com";
        String createBody = String.format(
                "{\"businessName\":\"Clean Salon\",\"ownerFullName\":\"Test Sahip\",\"ownerEmail\":\"%s\",\"ownerPassword\":\"guclu-sifre-1x7\",\"ownerPhone\":\"05391112277\",\"subscriptionYears\":1}",
                uniqueEmail
        );
        JsonNode createResp = read(mvc.perform(post("/api/admin/businesses")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(createBody))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        Long cleanBusinessId = createResp.get("id").asLong();

        // Sahip girişi
        String ownerLoginBody = String.format("{\"email\":\"%s\",\"password\":\"%s\"}", uniqueEmail, "guclu-sifre-1x7");
        JsonNode ownerLoginResp = read(mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content(ownerLoginBody))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        String cleanOwnerToken = "Bearer " + ownerLoginResp.get("accessToken").asText();

        // Boş PUT (değişiklik yok)
        mvc.perform(put("/api/admin/businesses/" + cleanBusinessId + "/profile")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());

        // Bildirim oluşmamalı
        JsonNode notifications = read(mvc.perform(get("/api/panel/notifications")
                        .header("Authorization", cleanOwnerToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        boolean hasAdminProfileEdit = false;
        for (JsonNode n : notifications) {
            if ("ADMIN_PROFILE_EDIT".equals(n.get("type").asText())) {
                hasAdminProfileEdit = true;
                break;
            }
        }
        assertThat(hasAdminProfileEdit).isFalse();
    }

    private JsonNode read(String body) throws Exception {
        return json.readTree(body);
    }
}
