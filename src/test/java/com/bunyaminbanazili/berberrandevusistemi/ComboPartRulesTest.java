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

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Paket (kombo) kuralları: aktif paketin parçası silinemez; paket içeriği serbestçe değişir; parçalar en az 2, aktif ve paket olmayan hizmetlerdir. */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {"app.email-verification-required=false"})
class ComboPartRulesTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    String owner;

    @BeforeEach
    void setup() throws Exception {
        String admin = "Bearer " + read(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"admin@test.com\",\"password\":\"admin12345\"}"))
                .andExpect(status().isOk())).get("accessToken").asText();
        String email = "kombo" + System.nanoTime() + "@test.com";
        mvc.perform(post("/api/admin/businesses").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"businessName\":\"Kombo Kuafor\",\"ownerFullName\":\"Ali Usta\",\"ownerEmail\":\"" + email
                        + "\",\"ownerPassword\":\"guclu-sifre-1x7\",\"ownerPhone\":\"05391112245\",\"subscriptionYears\":1}"))
                .andExpect(status().isCreated());
        owner = "Bearer " + read(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"guclu-sifre-1x7\"}"))
                .andExpect(status().isOk())).get("accessToken").asText();
    }

    @Test
    void partOfActiveCombo_cannotBeDeletedOrDeactivated_untilComboIsDeleted() throws Exception {
        long sac = create("Saç kesimi", null);
        long sakal = create("Sakal tıraşı", null);
        long kombo = create("Saç + sakal", "[" + sac + "," + sakal + "]");

        mvc.perform(delete("/api/owner/services/" + sac).header("Authorization", owner))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("Saç + sakal")));
        mvc.perform(put("/api/owner/services/" + sakal).header("Authorization", owner).contentType(MediaType.APPLICATION_JSON)
                        .content(body("Sakal tıraşı", null, false)))
                .andExpect(status().isConflict());

        // Paketin kendisi silinebilir; sonra parçası da silinir.
        mvc.perform(delete("/api/owner/services/" + kombo).header("Authorization", owner)).andExpect(status().is2xxSuccessful());
        mvc.perform(delete("/api/owner/services/" + sac).header("Authorization", owner)).andExpect(status().is2xxSuccessful());
    }

    @Test
    void existingSingleService_canBecomeCombo_withValidParts() throws Exception {
        long sac = create("Saç kesimi", null);
        long sakal = create("Sakal tıraşı", null);
        long eski = create("Saç + sakal", null);

        mvc.perform(put("/api/owner/services/" + eski).header("Authorization", owner).contentType(MediaType.APPLICATION_JSON)
                        .content(body("Saç + sakal", "[" + sac + "," + sakal + "]", null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.includesServiceIds.length()").value(2));

        // İçerik serbestçe değişir (sakal çıkar, fön girer); ama en az 2 hizmet kalmalı.
        long fon = create("Fön", null);
        mvc.perform(put("/api/owner/services/" + eski).header("Authorization", owner).contentType(MediaType.APPLICATION_JSON)
                        .content(body("Saç + sakal", "[" + sac + "," + fon + "]", null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.includesServiceIds.length()").value(2));
        mvc.perform(put("/api/owner/services/" + eski).header("Authorization", owner).contentType(MediaType.APPLICATION_JSON)
                        .content(body("Saç + sakal", "[" + sac + "]", null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("en az 2")));
        // Paketten çıkan sakal artık serbestçe silinir.
        mvc.perform(delete("/api/owner/services/" + sakal).header("Authorization", owner)).andExpect(status().is2xxSuccessful());
    }

    @Test
    void invalidParts_rejected() throws Exception {
        long sac = create("Saç kesimi", null);
        long sakal = create("Sakal tıraşı", null);
        long fon = create("Fön", null);
        long kombo = create("Saç + sakal", "[" + sac + "," + sakal + "]");

        // paket içinde paket
        expect400(create400("Büyük paket", "[" + kombo + "," + fon + "]"), "başka bir paketin");
        // pasif parça
        mvc.perform(delete("/api/owner/services/" + fon).header("Authorization", owner)).andExpect(status().is2xxSuccessful());
        expect400(create400("Fönlü paket", "[" + sac + "," + fon + "]"), "Pasif");
    }

    private long create(String name, String includes) throws Exception {
        return read(mvc.perform(post("/api/owner/services").header("Authorization", owner)
                .contentType(MediaType.APPLICATION_JSON).content(body(name, includes, null)))
                .andExpect(status().is2xxSuccessful())).get("id").asLong();
    }

    private ResultActions create400(String name, String includes) throws Exception {
        return mvc.perform(post("/api/owner/services").header("Authorization", owner)
                .contentType(MediaType.APPLICATION_JSON).content(body(name, includes, null)));
    }

    private void expect400(ResultActions r, String text) throws Exception {
        r.andExpect(status().isBadRequest()).andExpect(jsonPath("$.message", containsString(text)));
    }

    private static String body(String name, String includes, Boolean active) {
        return "{\"name\":\"" + name + "\",\"price\":100,\"durationMinutes\":30"
                + (includes != null ? ",\"includesServiceIds\":" + includes : "")
                + (active != null ? ",\"active\":" + active : "") + "}";
    }

    private JsonNode read(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }
}
