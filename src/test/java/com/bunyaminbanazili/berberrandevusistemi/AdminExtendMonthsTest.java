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
 * Aboneliğin ay ay uzatılması (extendMonths) testleri.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {"app.email-verification-required=false"})
class AdminExtendMonthsTest {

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

        // İşletme oluştur (1 yıllık)
        String uniqueEmail = "aylik" + System.nanoTime() + "@test.com";
        String createBody = String.format(
                "{\"businessName\":\"Aylik Kuafor\",\"ownerFullName\":\"Ali Usta\",\"ownerEmail\":\"%s\",\"ownerPassword\":\"guclu-sifre-1x7\",\"ownerPhone\":\"05391112244\",\"subscriptionYears\":1}",
                uniqueEmail
        );
        JsonNode createResp = read(mvc.perform(post("/api/admin/businesses")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(createBody))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        businessId = createResp.get("id").asLong();
    }

    @Test
    void patch_extendMonths_extendsFromExistingEnd() throws Exception {
        JsonNode updated = read(mvc.perform(patch("/api/admin/businesses/" + businessId)
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"extendMonths\":1}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());

        assertThat(updated.get("subscriptionEndsAt").asText())
                .isEqualTo(LocalDate.now().plusYears(1).plusMonths(1).toString());
        assertThat(updated.get("trial").asBoolean()).isFalse();
    }

    @Test
    void patch_extendMonths_fromPastEnd_usesToday() throws Exception {
        String past = LocalDate.now().minusDays(10).toString();
        String setBody = String.format("{\"endsAt\":\"%s\",\"trial\":true}", past);
        mvc.perform(patch("/api/admin/businesses/" + businessId)
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(setBody))
                .andExpect(status().isOk());

        JsonNode updated = read(mvc.perform(patch("/api/admin/businesses/" + businessId)
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"extendMonths\":1}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());

        assertThat(updated.get("subscriptionEndsAt").asText())
                .isEqualTo(LocalDate.now().plusMonths(1).toString());
        assertThat(updated.get("trial").asBoolean()).isFalse();
    }

    @Test
    void payment_extendMonths_extendsAndCreatesPayment() throws Exception {
        String today = LocalDate.now().toString();
        String paymentBody = String.format(
                "{\"amount\":500,\"paidOn\":\"%s\",\"method\":\"NAKIT\",\"extendMonths\":1}", today);

        mvc.perform(post("/api/admin/businesses/" + businessId + "/payments")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(paymentBody))
                .andExpect(status().isCreated());

        JsonNode business = getBusiness();
        assertThat(business.get("subscriptionEndsAt").asText())
                .isEqualTo(LocalDate.now().plusYears(1).plusMonths(1).toString());
    }

    @Test
    void bothExtendYearsAndMonths_rejected_andNoPayment() throws Exception {
        String before = getBusiness().get("subscriptionEndsAt").asText();

        mvc.perform(patch("/api/admin/businesses/" + businessId)
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"extendYears\":1,\"extendMonths\":1}"))
                .andExpect(status().isBadRequest());

        String today = LocalDate.now().toString();
        String paymentBody = String.format(
                "{\"amount\":500,\"paidOn\":\"%s\",\"method\":\"NAKIT\",\"extendYears\":1,\"extendMonths\":1}", today);
        mvc.perform(post("/api/admin/businesses/" + businessId + "/payments")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(paymentBody))
                .andExpect(status().isBadRequest());

        JsonNode payments = read(mvc.perform(get("/api/admin/businesses/" + businessId + "/payments")
                        .header("Authorization", adminToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(payments.size()).isZero();

        assertThat(getBusiness().get("subscriptionEndsAt").asText()).isEqualTo(before);
    }

    @Test
    void extendMonths_outOfRange_rejected() throws Exception {
        mvc.perform(patch("/api/admin/businesses/" + businessId)
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"extendMonths\":0}"))
                .andExpect(status().isBadRequest());

        mvc.perform(patch("/api/admin/businesses/" + businessId)
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"extendMonths\":13}"))
                .andExpect(status().isBadRequest());

        String today = LocalDate.now().toString();
        String zeroPayment = String.format(
                "{\"amount\":500,\"paidOn\":\"%s\",\"method\":\"NAKIT\",\"extendMonths\":0}", today);
        mvc.perform(post("/api/admin/businesses/" + businessId + "/payments")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(zeroPayment))
                .andExpect(status().isBadRequest());

        String thirteenPayment = String.format(
                "{\"amount\":500,\"paidOn\":\"%s\",\"method\":\"NAKIT\",\"extendMonths\":13}", today);
        mvc.perform(post("/api/admin/businesses/" + businessId + "/payments")
                        .header("Authorization", adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(thirteenPayment))
                .andExpect(status().isBadRequest());
    }

    private JsonNode getBusiness() throws Exception {
        JsonNode businesses = read(mvc.perform(get("/api/admin/businesses")
                        .header("Authorization", adminToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        for (JsonNode b : businesses) {
            if (b.get("id").asLong() == businessId.longValue()) return b;
        }
        throw new AssertionError("isletme listede yok: " + businessId);
    }

    private JsonNode read(String body) throws Exception {
        return json.readTree(body);
    }
}
