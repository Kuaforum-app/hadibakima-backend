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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties",
        properties = "app.email-verification-required=false")
class BusinessReminderNoteTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Test
    void reminderNoteAndLocationSavedAndReturnedInOwnerAndPanelMe() throws Exception {
        long n = System.nanoTime();
        String regBody = "{\"businessName\":\"Hatirlatma Test " + n + "\",\"fullName\":\"Ali Veli\","
                + "\"email\":\"ali" + n + "@test.com\",\"password\":\"hatirlatma-sifre-9\","
                + "\"phoneNumber\":\"05391110000\",\"category\":\"KUAFOR\",\"audience\":\"ERKEK\"}";
        JsonNode reg = read(mvc.perform(post("/api/auth/register-business")
                .contentType(MediaType.APPLICATION_JSON).content(regBody))
                .andExpect(status().isCreated()).andReturn()
                .getResponse().getContentAsString(StandardCharsets.UTF_8));
        String token = reg.get("accessToken").asText();

        // PUT ile konum + hatırlatma notu gönder (boşluklarla)
        String updateBody = "{\"latitude\":41.2867,\"longitude\":31.4253,\"reminderNote\":\"  Gelmeden 5 dk önce arayın.  \"}";
        mvc.perform(put("/api/owner/business")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content(updateBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reminderNote").value("Gelmeden 5 dk önce arayın."));

        // GET /api/panel/me ile doğrula
        mvc.perform(get("/api/panel/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.business.latitude").value(41.2867))
                .andExpect(jsonPath("$.business.longitude").value(31.4253))
                .andExpect(jsonPath("$.business.reminderNote").value("Gelmeden 5 dk önce arayın."));

        // reminderNote gönderilmezse mevcut değer korunur
        String bioOnly = "{\"bio\":\"Yeni hakkinda\"}";
        mvc.perform(put("/api/owner/business")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content(bioOnly))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reminderNote").value("Gelmeden 5 dk önce arayın."));

        // Sadece boşluk gönderilirse null olur
        String blankNote = "{\"reminderNote\":\"   \"}";
        JsonNode cleared = read(mvc.perform(put("/api/owner/business")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content(blankNote))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertThat(cleared.get("reminderNote").isNull()).isTrue();
    }

    @Test
    void reminderNoteTooLongRejected() throws Exception {
        long n = System.nanoTime();
        String regBody = "{\"businessName\":\"Uzun Not Test " + n + "\",\"fullName\":\"Ayşe Yılmaz\","
                + "\"email\":\"ayse" + n + "@test.com\",\"password\":\"hatirlatma-sifre-9\","
                + "\"phoneNumber\":\"05391110001\",\"category\":\"KUAFOR\",\"audience\":\"KADIN\"}";
        JsonNode reg = read(mvc.perform(post("/api/auth/register-business")
                .contentType(MediaType.APPLICATION_JSON).content(regBody))
                .andExpect(status().isCreated()).andReturn()
                .getResponse().getContentAsString(StandardCharsets.UTF_8));
        String token = reg.get("accessToken").asText();

        String longNote = "A".repeat(301);
        String body = "{\"reminderNote\":\"" + longNote + "\"}";
        mvc.perform(put("/api/owner/business")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
    }

    private JsonNode read(String s) throws Exception {
        return json.readTree(s);
    }
}
