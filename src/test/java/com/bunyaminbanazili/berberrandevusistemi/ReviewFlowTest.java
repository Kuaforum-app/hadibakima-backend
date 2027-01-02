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
        properties = {"app.email-verification-required=false", "app.reviews.enabled=true"})
class ReviewFlowTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Test
    void completedReviewLifecyclePublicSummaryOwnerReplyAndDuplicateGuard() throws Exception {
        JsonNode reg = registerOwner("Yorum Salon");
        String owner = reg.get("accessToken").asText();
        String slug = reg.get("businessSlug").asText();

        // Hizmet ekle
        JsonNode svc = read(mvc.perform(post("/api/owner/services")
                        .header("Authorization", "Bearer " + owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Kesim + Fön","price":500,"durationMinutes":45,"sortOrder":1}
                                """))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        long serviceId = svc.get("id").asLong();

        // Geçmişte manuel randevu ekle -> otomatik COMPLETED olur + manageUrl'den token al
        String pastTime = LocalDateTime.now().minusHours(2).withMinute(0).withSecond(0).withNano(0)
                .format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        JsonNode completedAppt = read(mvc.perform(post("/api/panel/appointments")
                        .header("Authorization", "Bearer " + owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "serviceIds": [%d],
                                  "startTime": "%s",
                                  "customerName": "Selin Yılmaz",
                                  "customerPhone": "0532 555 66 77",
                                  "durationMinutes": 45
                                }
                                """.formatted(serviceId, pastTime)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        String manageUrl = completedAppt.get("manageUrl").asText();
        String token = manageUrl.substring(manageUrl.lastIndexOf('/') + 1);

        // Tamamlanan randevuya 5 yıldız yorum bırak
        JsonNode created = read(mvc.perform(post("/api/public/appointments/" + token + "/review")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"rating": 5, "comment": "Harika ilgi, tam saatinde aldılar."}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.rating").value(5))
                .andExpect(jsonPath("$.customerDisplayName").value("Selin Y."))
                .andExpect(jsonPath("$.serviceSummary").value("Kesim + Fön"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        long reviewId = created.get("id").asLong();

        // Aynı randevuya ikinci yorum -> 409 Conflict
        mvc.perform(post("/api/public/appointments/" + token + "/review")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"rating": 4, "comment": "Tekrar deneme"}
                                """))
                .andExpect(status().isConflict());

        // /r/{token} yanıtında review döner
        mvc.perform(get("/api/public/appointments/" + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.review.id").value(reviewId))
                .andExpect(jsonPath("$.review.rating").value(5));

        // İşletme sahibi yanıt yazar
        mvc.perform(put("/api/owner/reviews/" + reviewId + "/reply")
                        .header("Authorization", "Bearer " + owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"reply": "Çok teşekkür ederiz Selin Hanım, yine bekleriz!"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ownerReply").value("Çok teşekkür ederiz Selin Hanım, yine bekleriz!"));

        // Halka açık işletme sayfası ortalama puan + adet döner
        mvc.perform(get("/api/public/businesses/" + slug))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.averageRating").value(5.0))
                .andExpect(jsonPath("$.reviewCount").value(1));

        // Halka açık değerlendirmeler ucu + panel listesi
        mvc.perform(get("/api/public/businesses/" + slug + "/reviews"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.averageRating").value(5.0))
                .andExpect(jsonPath("$.reviewCount").value(1))
                .andExpect(jsonPath("$.distribution[4]").value(1))
                .andExpect(jsonPath("$.reviews[0].ownerReply").value("Çok teşekkür ederiz Selin Hanım, yine bekleriz!"));

        mvc.perform(get("/api/panel/reviews").header("Authorization", "Bearer " + owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewCount").value(1));

        // Hesap silmede değerlendirmeler FK hatası vermeden temizlenir
        mvc.perform(post("/api/panel/me/delete-account")
                        .header("Authorization", "Bearer " + owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"yorum-sifre-9\"}"))
                .andExpect(status().isNoContent());
    }

    @Test
    void nonCompletedRejectedAndCrossTenantReplyBlocked() throws Exception {
        JsonNode regA = registerOwner("Yorum A");
        String ownerA = regA.get("accessToken").asText();
        String ownerB = registerOwner("Yorum B").get("accessToken").asText();

        JsonNode svc = read(mvc.perform(post("/api/owner/services")
                        .header("Authorization", "Bearer " + ownerA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Saç Kesimi","price":300,"durationMinutes":30,"sortOrder":1}
                                """))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        long serviceId = svc.get("id").asLong();

        // Gelecekte CONFIRMED randevu -> değerlendirme 400 dönmeli
        String futureTime = LocalDateTime.now().plusDays(1).withHour(14).withMinute(0).withSecond(0).withNano(0)
                .format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        JsonNode futureAppt = read(mvc.perform(post("/api/panel/appointments")
                        .header("Authorization", "Bearer " + ownerA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "serviceIds": [%d],
                                  "startTime": "%s",
                                  "customerName": "Ali Demir",
                                  "customerPhone": "0533 111 22 33",
                                  "durationMinutes": 30
                                }
                                """.formatted(serviceId, futureTime)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        String futureUrl = futureAppt.get("manageUrl").asText();
        String futureToken = futureUrl.substring(futureUrl.lastIndexOf('/') + 1);

        mvc.perform(post("/api/public/appointments/" + futureToken + "/review")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rating\":5}"))
                .andExpect(status().isBadRequest());

        // Geçmişte COMPLETED randevuya yorum -> başka işletme yanıtlayamaz (404)
        String pastTime = LocalDateTime.now().minusHours(2).withMinute(0).withSecond(0).withNano(0)
                .format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        JsonNode pastAppt = read(mvc.perform(post("/api/panel/appointments")
                        .header("Authorization", "Bearer " + ownerA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "serviceIds": [%d],
                                  "startTime": "%s",
                                  "customerName": "Can Kaya",
                                  "customerPhone": "0534 111 22 33",
                                  "durationMinutes": 30
                                }
                                """.formatted(serviceId, pastTime)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        String pastUrl = pastAppt.get("manageUrl").asText();
        String pastToken = pastUrl.substring(pastUrl.lastIndexOf('/') + 1);

        long reviewId = read(mvc.perform(post("/api/public/appointments/" + pastToken + "/review")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rating\":4,\"comment\":\"Güzel\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8))
                .get("id").asLong();

        mvc.perform(put("/api/owner/reviews/" + reviewId + "/reply")
                        .header("Authorization", "Bearer " + ownerB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reply\":\"Yetkisiz\"}"))
                .andExpect(status().isNotFound());
    }

    private JsonNode registerOwner(String prefix) throws Exception {
        long n = System.nanoTime();
        String body = """
                {
                  "businessName": "%s %d",
                  "fullName": "Sahip",
                  "email": "rev-%d@test.app",
                  "password": "yorum-sifre-9",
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
