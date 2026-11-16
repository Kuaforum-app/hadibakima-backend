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

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** İşletme türü ve kitlesi: kayıtta alınır, sahip değiştirebilir, web listesinde ve işletme sayfasında görünür. */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties",
        properties = "app.email-verification-required=false")
class BusinessCategoryTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Test
    void categoryAndAudienceFlowFromRegistrationToPublicList() throws Exception {
        String body = "{\"businessName\":\"Isilti Guzellik\",\"fullName\":\"Ayse Kaya\",\"email\":\"ayse@isilti.com\","
                + "\"password\":\"isilti-sifre-1\",\"phoneNumber\":\"05391112255\","
                + "\"category\":\"GUZELLIK\",\"audience\":\"KADIN\"}";
        JsonNode reg = read(mvc.perform(post("/api/auth/register-business")
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated()).andReturn()
                .getResponse().getContentAsString(StandardCharsets.UTF_8));
        String slug = reg.get("businessSlug").asText();
        String auth = "Bearer " + reg.get("accessToken").asText();

        JsonNode item = listItem(slug);
        assertThat(item.get("category").asText()).isEqualTo("GUZELLIK");
        assertThat(item.get("audience").asText()).isEqualTo("KADIN");

        // Sahip kitleyi değiştirir; gönderilmeyen tür aynı kalır
        mvc.perform(put("/api/owner/business").header("Authorization", auth)
                .contentType(MediaType.APPLICATION_JSON).content("{\"audience\":\"KARMA\"}")).andExpect(status().isOk());
        JsonNode page = read(mvc.perform(get("/api/public/businesses/" + slug)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertThat(page.get("category").asText()).isEqualTo("GUZELLIK");
        assertThat(page.get("audience").asText()).isEqualTo("KARMA");

        // Geçersiz değer reddedilir
        mvc.perform(put("/api/owner/business").header("Authorization", auth)
                .contentType(MediaType.APPLICATION_JSON).content("{\"category\":\"BERBER\"}")).andExpect(status().isBadRequest());
    }

    @Test
    void registrationWithoutCategoryStillWorks() throws Exception {
        String body = "{\"businessName\":\"Eski Surum\",\"fullName\":\"Can Er\",\"email\":\"can@eski.com\","
                + "\"password\":\"eski-surum-1\",\"phoneNumber\":\"05391112266\"}";
        JsonNode reg = read(mvc.perform(post("/api/auth/register-business")
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated()).andReturn()
                .getResponse().getContentAsString(StandardCharsets.UTF_8));
        JsonNode item = listItem(reg.get("businessSlug").asText());
        assertThat(item.get("category").isNull()).isTrue();
        assertThat(item.get("audience").isNull()).isTrue();
    }

    private JsonNode listItem(String slug) throws Exception {
        JsonNode list = read(mvc.perform(get("/api/public/businesses")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        for (JsonNode n : list) if (n.get("slug").asText().equals(slug)) return n;
        throw new AssertionError("Listede yok: " + slug);
    }

    private JsonNode read(String s) throws Exception {
        return json.readTree(s);
    }
}
