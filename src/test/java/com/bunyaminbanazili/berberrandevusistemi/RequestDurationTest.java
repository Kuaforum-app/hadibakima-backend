package com.bunyaminbanazili.berberrandevusistemi;

import com.bunyaminbanazili.berberrandevusistemi.entity.SaloonService;
import com.bunyaminbanazili.berberrandevusistemi.service.AppointmentService;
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

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Online istek, seçilen hizmetlerin toplam süresi kadar yer tutar (M8, 22 Kasım):
 * 10:30'da onaylı randevu varken 30 dk'lık hizmet 10:00'a sığar, 90 dk'lık sığmaz.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {"app.email-verification-required=false", "app.max-active-bookings-per-phone=3"})
class RequestDurationTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    String token;
    String slug;
    long shortService;   // 30 dk
    long longService;    // 90 dk
    LocalDate day;

    @BeforeEach
    void setup() throws Exception {
        JsonNode reg = read(mvc.perform(post("/api/auth/register-business")
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"businessName":"Sure Berber","fullName":"Ahmet Usta","email":"sure%d@test.com",
                                 "password":"guclu-sifre-1x7","phoneNumber":"05391112233"}
                                """.formatted(System.nanoTime())))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        token = "Bearer " + reg.get("accessToken").asText();
        slug = reg.get("businessSlug").asText();
        shortService = createService("Sakal", 30);
        longService = createService("Saç Boya", 90);

        LocalDate d = LocalDate.now().plusDays(2);
        day = d.getDayOfWeek() == DayOfWeek.SUNDAY ? d.plusDays(1) : d;

        // 10:30–11:00 onaylı (elle eklenen) randevu
        mvc.perform(post("/api/panel/appointments").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"staffId":null,"serviceIds":[%d],"startTime":"%sT10:30:00","customerName":"Dolu",
                                 "customerPhone":"05320000001","durationMinutes":30}
                                """.formatted(shortService, day)))
                .andExpect(status().isCreated());
    }

    @Test
    void slots_followTotalServiceDuration() throws Exception {
        assertThat(slots(shortService)).contains("10:00:00").doesNotContain("10:30:00");
        // 90 dk: 09:30 ve 10:00 10:30'a çarpar; 09:00 tam 10:30'da biter
        assertThat(slots(longService)).contains("09:00:00", "11:00:00")
                .doesNotContain("09:30:00", "10:00:00", "10:30:00");
        // İki hizmet birlikte = 120 dk
        assertThat(slots(shortService, longService)).contains("11:00:00").doesNotContain("09:00:00");
    }

    @Test
    void request_holdsTotalDuration_andRejectsWhenItDoesNotFit() throws Exception {
        JsonNode ok = read(book(shortService, "05320000002").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());
        assertThat(ok.get("endTime").asText()).endsWith("10:30:00");

        book(longService, "05320000003").andExpect(status().isConflict());
    }

    @Test
    void combo_cannotBeSelectedWithItsPart() throws Exception {
        long combo = createService("Sakal + Boya", 120);
        mvc.perform(put("/api/owner/services/" + combo).header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"name":"Sakal + Boya","price":350.00,"durationMinutes":120,"includesServiceIds":[%d,%d]}
                                """.formatted(shortService, longService)))
                .andExpect(status().isOk());

        mvc.perform(get("/api/public/businesses/" + slug + "/availability")
                        .param("serviceIds", combo + "," + shortService).param("date", day.toString()))
                .andExpect(status().isBadRequest());
        assertThat(slots(combo)).contains("11:00:00");
    }

    @Test
    void requestMinutes_defaultsWhenNoDuration() {
        assertThat(AppointmentService.requestMinutes(List.of(svc(null)))).isEqualTo(AppointmentService.DEFAULT_REQUEST_MINUTES);
        assertThat(AppointmentService.requestMinutes(List.of(svc(15)))).isEqualTo(AppointmentService.MIN_DURATION_MINUTES);
        assertThat(AppointmentService.requestMinutes(List.of(svc(45), svc(null), svc(30)))).isEqualTo(75);
    }

    // ---------- yardımcılar ----------

    private long createService(String name, int minutes) throws Exception {
        return read(mvc.perform(post("/api/owner/services").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"name":"%s","price":200.00,"durationMinutes":%d,"sortOrder":0}
                                """.formatted(name, minutes)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    private List<String> slots(long... serviceIds) throws Exception {
        StringBuilder ids = new StringBuilder();
        for (long id : serviceIds) ids.append(ids.isEmpty() ? "" : ",").append(id);
        JsonNode arr = read(mvc.perform(get("/api/public/businesses/" + slug + "/availability")
                        .param("serviceIds", ids.toString()).param("date", day.toString()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        List<String> times = new ArrayList<>();
        arr.forEach(n -> times.add(n.get("time").asText()));
        return times;
    }

    private org.springframework.test.web.servlet.ResultActions book(long serviceId, String phone) throws Exception {
        return mvc.perform(post("/api/public/businesses/" + slug + "/appointments")
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"staffId":null,"serviceIds":[%d],"startTime":"%sT10:00:00",
                         "customerName":"Ali","customerPhone":"%s"}
                        """.formatted(serviceId, day, phone)));
    }

    private static SaloonService svc(Integer minutes) {
        SaloonService s = new SaloonService();
        s.setDurationMinutes(minutes);
        return s;
    }

    private JsonNode read(String body) throws Exception {
        return json.readTree(body);
    }
}
