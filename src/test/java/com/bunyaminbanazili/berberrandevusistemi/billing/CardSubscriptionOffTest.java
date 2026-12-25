package com.bunyaminbanazili.berberrandevusistemi.billing;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** iyzico kapalıyken kart aboneliği uçları: durum, form açma ve bildirim. */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {"app.email-verification-required=false"})
class CardSubscriptionOffTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    @Test
    void iyzicoKapaliyken_kartAbonelikKapali() throws Exception {
        String admin = "Bearer " + read(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"admin@test.com\",\"password\":\"admin12345\"}"))
                .andExpect(status().isOk())).get("accessToken").asText();

        String email = "kartkapali" + System.nanoTime() + "@test.com";
        mvc.perform(post("/api/admin/businesses").header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"businessName\":\"Kart Kapali Kuafor\",\"ownerFullName\":\"Ali Usta\",\"ownerEmail\":\"" + email
                        + "\",\"ownerPassword\":\"guclu-sifre-1x7\",\"ownerPhone\":\"05391112247\",\"subscriptionYears\":1}"))
                .andExpect(status().isCreated());

        String owner = "Bearer " + read(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"guclu-sifre-1x7\"}"))
                .andExpect(status().isOk())).get("accessToken").asText();

        JsonNode st = read(mvc.perform(get("/api/owner/card-subscription").header("Authorization", owner))
                .andExpect(status().isOk()));
        assertThat(st.path("available").asBoolean()).isFalse();

        mvc.perform(post("/api/owner/card-subscription/checkout").header("Authorization", owner)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"plan\":\"PRO\",\"period\":\"AYLIK\",\"firstName\":\"Ayşe\",\"lastName\":\"Yılmaz\","
                        + "\"phone\":\"0532 123 45 67\",\"identityNumber\":\"10000000146\","
                        + "\"address\":\"Kadıköy Mah. No:1\",\"city\":\"İstanbul\",\"termsAccepted\":true}"))
                .andExpect(status().isBadRequest());

        mvc.perform(post("/api/public/iyzico/webhook")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
                .andExpect(status().isForbidden());
    }

    private JsonNode read(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }
}
