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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Yönetim paneli servis ve uç testleri.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {"app.email-verification-required=false"})
class AdminPanelTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    String adminToken;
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
    }

    @Test
    void payment_addsToLedger_extends_andAudits() throws Exception {
        String today = LocalDate.now().toString();
        String paymentBody = String.format(
                "{\"amount\":1500,\"paidOn\":\"%s\",\"method\":\"HAVALE\",\"note\":\"Kasim\",\"extendYears\":1}",
                today
        );
        JsonNode addResp = read(mvc.perform(post("/api/admin/businesses/" + businessId + "/payments")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(paymentBody))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());

        assertThat(addResp.get("createdBy").asText()).isEqualTo("admin@test.com");

        JsonNode payments = read(mvc.perform(get("/api/admin/businesses/" + businessId + "/payments")
                        .header("Authorization", adminToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(payments.size()).isEqualTo(1);

        JsonNode overview = read(mvc.perform(get("/api/admin/overview")
                        .header("Authorization", adminToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(new java.math.BigDecimal(overview.get("revenueThisMonth").asText())).isGreaterThanOrEqualTo(new java.math.BigDecimal("1500"));

        JsonNode audit = read(mvc.perform(get("/api/admin/audit")
                        .header("Authorization", adminToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        boolean hasOdeme = false, hasAcildi = false;
        for (JsonNode a : audit) {
            String action = a.get("action").asText();
            if ("ODEME_EKLENDI".equals(action)) hasOdeme = true;
            if ("ISLETME_ACILDI".equals(action)) hasAcildi = true;
        }
        assertThat(hasOdeme).isTrue();
        assertThat(hasAcildi).isTrue();

        JsonNode businesses = read(mvc.perform(get("/api/admin/businesses")
                        .header("Authorization", adminToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        String endsAt = null;
        for (JsonNode b : businesses) {
            if (b.get("id").asLong() == businessId) endsAt = b.get("subscriptionEndsAt").asText();
        }
        assertThat(endsAt).isEqualTo(LocalDate.now().plusYears(2).toString());
    }

    @Test
    void payment_rejectsInvalid() throws Exception {
        String today = LocalDate.now().toString();

        // Geçersiz method
        String badMethod = String.format("{\"amount\":100,\"paidOn\":\"%s\",\"method\":\"BITCOIN\",\"note\":\"x\"}", today);
        mvc.perform(post("/api/admin/businesses/" + businessId + "/payments")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(badMethod))
                .andExpect(status().isBadRequest());

        // Geçersiz amount
        String badAmount = String.format("{\"amount\":0,\"paidOn\":\"%s\",\"method\":\"NAKIT\"}", today);
        mvc.perform(post("/api/admin/businesses/" + businessId + "/payments")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(badAmount))
                .andExpect(status().isBadRequest());

        // Olmayan işletme
        String validBody = String.format("{\"amount\":100,\"paidOn\":\"%s\",\"method\":\"NAKIT\"}", today);
        mvc.perform(post("/api/admin/businesses/999999/payments")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(validBody))
                .andExpect(status().isNotFound());
    }

    @Test
    void notes_andFollowUp() throws Exception {
        // Not ekle
        String noteBody = "{\"text\":\"Aradim, pazartesi\"}";
        JsonNode addNote = read(mvc.perform(post("/api/admin/businesses/" + businessId + "/notes")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(noteBody))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        assertThat(addNote.get("text").asText()).isEqualTo("Aradim, pazartesi");

        // Notları listele
        JsonNode notes = read(mvc.perform(get("/api/admin/businesses/" + businessId + "/notes")
                        .header("Authorization", adminToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(notes.size()).isEqualTo(1);

        // followUpOn ayarla
        String today = LocalDate.now().toString();
        String patchBody = String.format("{\"followUpOn\":\"%s\"}", today);
        JsonNode updated = read(mvc.perform(patch("/api/admin/businesses/" + businessId)
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(patchBody))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(updated.get("followUpOn").asText()).isEqualTo(today);

        // Overview'da followUpsDue içinde olmalı
        JsonNode overview = read(mvc.perform(get("/api/admin/overview")
                        .header("Authorization", adminToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        JsonNode followUps = overview.get("followUpsDue");
        boolean found = false;
        for (JsonNode b : followUps) {
            if (b.get("id").asLong() == businessId) {
                found = true;
                break;
            }
        }
        assertThat(found).isTrue();

        // clearFollowUp
        String clearBody = "{\"clearFollowUp\":true}";
        JsonNode cleared = read(mvc.perform(patch("/api/admin/businesses/" + businessId)
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(clearBody))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(cleared.get("followUpOn").isNull()).isTrue();
    }

    @Test
    void ownerLogin_updatesLastSeen() throws Exception {
        String email = "gorulme" + System.nanoTime() + "@test.com";
        long id = read(mvc.perform(post("/api/admin/businesses").header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(String.format(
                                "{\"businessName\":\"Gorulme Kuafor\",\"ownerFullName\":\"Veli Usta\",\"ownerEmail\":\"%s\",\"ownerPassword\":\"guclu-sifre-1x7\",\"ownerPhone\":\"05391112255\",\"subscriptionYears\":1}", email)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();
        assertThat(lastSeen(id).isNull()).isTrue();

        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(String.format("{\"email\":\"%s\",\"password\":\"guclu-sifre-1x7\"}", email)))
                .andExpect(status().isOk());
        assertThat(lastSeen(id).isNull()).isFalse();
    }

    private JsonNode lastSeen(long id) throws Exception {
        for (JsonNode b : read(mvc.perform(get("/api/admin/businesses").header("Authorization", adminToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString())) {
            if (b.get("id").asLong() == id) return b.get("lastSeenAt");
        }
        throw new AssertionError("isletme listede yok: " + id);
    }

    @Test
    void adminEndpoints_requireAuth() throws Exception {
        mvc.perform(get("/api/admin/overview"))
                .andExpect(status().is4xxClientError());
    }

    private JsonNode read(String body) throws Exception {
        return json.readTree(body);
    }
}
