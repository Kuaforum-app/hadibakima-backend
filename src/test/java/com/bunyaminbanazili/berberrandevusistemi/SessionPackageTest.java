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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties",
        properties = "app.email-verification-required=false")
class SessionPackageTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Test
    void createUseUndoUpdateAndCompleteLifecycle() throws Exception {
        String token = registerOwner("Seans Salon");

        // 2 seanslık paket oluştur
        String createBody = """
                {
                  "customerName": "Ayşe Yılmaz",
                  "customerPhone": "0532 444 55 66",
                  "title": "Lazer Epilasyon",
                  "totalSessions": 2,
                  "totalPrice": 4000,
                  "paidAmount": 2000,
                  "note": "Tüm bacak"
                }
                """;
        JsonNode created = read(mvc.perform(post("/api/panel/packages")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content(createBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.customerPhone").value("5324445566"))
                .andExpect(jsonPath("$.totalSessions").value(2))
                .andExpect(jsonPath("$.completedSessions").value(0))
                .andExpect(jsonPath("$.remainingSessions").value(2))
                .andExpect(jsonPath("$.remainingAmount").value(2000))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        long pkgId = created.get("id").asLong();

        // Telefon ve arama ile listeleme
        mvc.perform(get("/api/panel/packages?phone=05324445566&status=ACTIVE")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(pkgId));

        // 1. seansı kullan
        JsonNode afterFirst = read(mvc.perform(post("/api/panel/packages/" + pkgId + "/use")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"1. seans doz 12\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.completedSessions").value(1))
                .andExpect(jsonPath("$.summary.remainingSessions").value(1))
                .andExpect(jsonPath("$.summary.status").value("ACTIVE"))
                .andExpect(jsonPath("$.usages.length()").value(1))
                .andExpect(jsonPath("$.usages[0].sessionNumber").value(1))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        long usage1Id = afterFirst.get("usages").get(0).get("id").asLong();

        // 2. seansı kullan → otomatik COMPLETED
        JsonNode afterSecond = read(mvc.perform(post("/api/panel/packages/" + pkgId + "/use")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.completedSessions").value(2))
                .andExpect(jsonPath("$.summary.remainingSessions").value(0))
                .andExpect(jsonPath("$.summary.status").value("COMPLETED"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        long usage2Id = afterSecond.get("usages").get(0).get("id").asLong();
        assertThat(usage2Id).isNotEqualTo(usage1Id);

        // Tamamlanan paketten 3. seans düşülemez (400)
        mvc.perform(post("/api/panel/packages/" + pkgId + "/use")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest());

        // 2. seansı geri al → tekrar ACTIVE
        mvc.perform(delete("/api/panel/packages/" + pkgId + "/usages/" + usage2Id)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.completedSessions").value(1))
                .andExpect(jsonPath("$.summary.remainingSessions").value(1))
                .andExpect(jsonPath("$.summary.status").value("ACTIVE"))
                .andExpect(jsonPath("$.usages.length()").value(1));

        // Ödenen tutar toplamdan büyük olamaz (400)
        mvc.perform(patch("/api/panel/packages/" + pkgId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"paidAmount\":5000}"))
                .andExpect(status().isBadRequest());

        // Kalan ödemeyi kapat
        mvc.perform(patch("/api/panel/packages/" + pkgId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"paidAmount\":4000}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.remainingAmount").value(0));
    }

    @Test
    void tenantIsolationAndStaffDeleteForbiddenAndAccountDeletion() throws Exception {
        String ownerA = registerOwner("Salon A");
        String ownerB = registerOwner("Salon B");

        String createBody = """
                {
                  "customerName": "Zeynep Kaya",
                  "customerPhone": "0533 111 22 33",
                  "title": "Cilt Bakımı",
                  "totalSessions": 6
                }
                """;
        JsonNode created = read(mvc.perform(post("/api/panel/packages")
                        .header("Authorization", "Bearer " + ownerA)
                        .contentType(MediaType.APPLICATION_JSON).content(createBody))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        long pkgId = created.get("id").asLong();

        // Salon B göremez, kullanamaz, silemez (404)
        mvc.perform(get("/api/panel/packages/" + pkgId)
                        .header("Authorization", "Bearer " + ownerB))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/panel/packages/" + pkgId + "/use")
                        .header("Authorization", "Bearer " + ownerB))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/panel/packages/" + pkgId)
                        .header("Authorization", "Bearer " + ownerB))
                .andExpect(status().isNotFound());

        // Salon A'da çalışan ekle: çalışan seans düşebilir ama paketi silemez (403)
        long n = System.nanoTime();
        String staffEmail = "staff" + n + "@test.com";
        String staffPass = "seans-personel-9";
        mvc.perform(post("/api/owner/staff")
                        .header("Authorization", "Bearer " + ownerA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Elif Usta\",\"email\":\"" + staffEmail + "\",\"password\":\"" + staffPass + "\"}"))
                .andExpect(status().isCreated());
        JsonNode staffLogin = read(mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + staffEmail + "\",\"password\":\"" + staffPass + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        String staffToken = staffLogin.get("accessToken").asText();

        mvc.perform(post("/api/panel/packages/" + pkgId + "/use")
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usages[0].staffName").value("Elif Usta"));

        mvc.perform(delete("/api/panel/packages/" + pkgId)
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isForbidden());

        // Sahip hesabı silince seans paketleri ve kullanımları FK hatası vermeden temizlenir
        mvc.perform(post("/api/panel/me/delete-account")
                        .header("Authorization", "Bearer " + ownerA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"seans-sifre-9\"}"))
                .andExpect(status().isNoContent());
    }

    private String registerOwner(String prefix) throws Exception {
        long n = System.nanoTime();
        String body = "{\"businessName\":\"" + prefix + " " + n + "\",\"fullName\":\"Sahip\","
                + "\"email\":\"owner" + n + "@test.com\",\"password\":\"seans-sifre-9\","
                + "\"phoneNumber\":\"05391110000\",\"category\":\"GUZELLIK\",\"audience\":\"KADIN\"}";
        JsonNode reg = read(mvc.perform(post("/api/auth/register-business")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn()
                .getResponse().getContentAsString(StandardCharsets.UTF_8));
        return reg.get("accessToken").asText();
    }

    private JsonNode read(String raw) throws Exception {
        return json.readTree(raw);
    }
}
