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
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties",
        properties = "app.email-verification-required=false")
class AnnouncementFlowTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Test
    void announcementLifecycleShowcaseRecipientsAndAccountDeletion() throws Exception {
        JsonNode reg = registerOwner("Duyuru Salon");
        String owner = reg.get("accessToken").asText();
        String slug = reg.get("businessSlug").asText();

        // Hizmet + müşteri + gelecekte randevu ekle
        long serviceId = read(mvc.perform(post("/api/owner/services")
                        .header("Authorization", "Bearer " + owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Kesim","price":400,"durationMinutes":30,"sortOrder":1}
                                """))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8))
                .get("id").asLong();

        mvc.perform(put("/api/panel/customers")
                        .header("Authorization", "Bearer " + owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"Ayşe Kaya","phone":"0532 111 22 33","note":"VIP"}
                                """))
                .andExpect(status().isOk());

        String futureTime = LocalDateTime.now().plusDays(2).withHour(14).withMinute(0).withSecond(0).withNano(0)
                .format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        JsonNode appt = read(mvc.perform(post("/api/panel/appointments")
                        .header("Authorization", "Bearer " + owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "serviceIds": [%d],
                                  "startTime": "%s",
                                  "customerName": "Zeynep Demir",
                                  "customerPhone": "0533 222 33 44",
                                  "durationMinutes": 30
                                }
                                """.formatted(serviceId, futureTime)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        String manageUrl = appt.get("manageUrl").asText();
        String token = manageUrl.substring(manageUrl.lastIndexOf('/') + 1);

        // Hedef kitle önizlemesi: ALL=2, UPCOMING=1
        mvc.perform(get("/api/owner/announcements/audience-preview")
                        .header("Authorization", "Bearer " + owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.all").value(2))
                .andExpect(jsonPath("$.upcoming").value(1));

        // ALL hedef kitleli + vitrinde görünen duyuru oluştur
        JsonNode created = read(mvc.perform(post("/api/owner/announcements")
                        .header("Authorization", "Bearer " + owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Bayram Çalışma Saatleri",
                                  "message": "Bayramın 1. günü kapalıyız, diğer günler açığız.",
                                  "kind": "HOLIDAY",
                                  "audience": "ALL",
                                  "showOnShowcase": true,
                                  "expiresInDays": 7
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.summary.totalRecipients").value(2))
                .andExpect(jsonPath("$.summary.pendingCount").value(2))
                .andExpect(jsonPath("$.recipients.length()").value(2))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        long annId = created.get("summary").get("id").asLong();
        long firstRecipientId = created.get("recipients").get(0).get("id").asLong();

        // Halka açık işletme sayfasında ve aktif randevu takip sayfasında görünür
        mvc.perform(get("/api/public/businesses/" + slug))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.announcements[0].title").value("Bayram Çalışma Saatleri"));

        mvc.perform(get("/api/public/appointments/" + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activeAnnouncement.title").value("Bayram Çalışma Saatleri"));

        // İlk alıcıyı SENT işaretle -> sentCount=1, pendingCount=1
        mvc.perform(patch("/api/owner/announcements/" + annId + "/recipients/" + firstRecipientId)
                        .header("Authorization", "Bearer " + owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SENT\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SENT"));

        mvc.perform(get("/api/owner/announcements")
                        .header("Authorization", "Bearer " + owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].sentCount").value(1))
                .andExpect(jsonPath("$[0].pendingCount").value(1));

        // Vitrinden kaldır (active=false) -> artık halka açık vitrinde görünmez
        mvc.perform(patch("/api/owner/announcements/" + annId)
                        .header("Authorization", "Bearer " + owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        mvc.perform(get("/api/public/businesses/" + slug))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.announcements.length()").value(0));

        // Hesap silmede FK hatası vermeden duyuru ve alıcılar temizlenir
        mvc.perform(post("/api/panel/me/delete-account")
                        .header("Authorization", "Bearer " + owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"duyuru-sifre-9\"}"))
                .andExpect(status().isNoContent());
    }

    @Test
    void tenantIsolationAndDisabledReviewsByDefault() throws Exception {
        JsonNode regA = registerOwner("Duyuru A");
        String ownerA = regA.get("accessToken").asText();
        String ownerB = registerOwner("Duyuru B").get("accessToken").asText();

        long annId = read(mvc.perform(post("/api/owner/announcements")
                        .header("Authorization", "Bearer " + ownerA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "Yeni Hizmet",
                                  "message": "Keratin bakım eklendi.",
                                  "kind": "CAMPAIGN",
                                  "audience": "SHOWCASE_ONLY"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.summary.totalRecipients").value(0))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8))
                .get("summary").get("id").asLong();

        // Başka işletme göremez / silemez (404)
        mvc.perform(get("/api/owner/announcements/" + annId)
                        .header("Authorization", "Bearer " + ownerB))
                .andExpect(status().isNotFound());

        mvc.perform(delete("/api/owner/announcements/" + annId)
                        .header("Authorization", "Bearer " + ownerB))
                .andExpect(status().isNotFound());

        // Rafa kaldırılan değerlendirme ucu varsayılan olarak kapalı (404)
        mvc.perform(post("/api/public/appointments/olmayan-token/review")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rating\":5}"))
                .andExpect(status().isNotFound());
    }

    private JsonNode registerOwner(String prefix) throws Exception {
        long n = System.nanoTime();
        String body = """
                {
                  "businessName": "%s %d",
                  "fullName": "Sahip",
                  "email": "ann-%d@test.app",
                  "password": "duyuru-sifre-9",
                  "phoneNumber": "05321112233",
                  "category": "KUAFOR",
                  "audience": "KARMA"
                }
                """.formatted(prefix, n, n);
        String resp = mvc.perform(post("/api/auth/register-business")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return read(resp);
    }

    private JsonNode read(String s) throws Exception {
        return json.readTree(s);
    }
}
