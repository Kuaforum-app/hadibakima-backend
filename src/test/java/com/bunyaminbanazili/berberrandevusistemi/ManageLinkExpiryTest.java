package com.bunyaminbanazili.berberrandevusistemi;

import com.bunyaminbanazili.berberrandevusistemi.ratelimit.RateLimitFilter;
import com.bunyaminbanazili.berberrandevusistemi.service.AppointmentService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** G-19: randevu linki bitişten 30 gün sonra açılmaz. G-25: IPv6 hız sınırı /64 bloğuna göre. */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties",
        properties = "app.email-verification-required=false")
class ManageLinkExpiryTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;

    @Test
    void eskiRandevununLinkiAcilmaz() throws Exception {
        String email = "link" + System.nanoTime() + "@test.com";
        JsonNode reg = json.readTree(mvc.perform(post("/api/auth/register-business")
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"businessName":"Link Berber","fullName":"Ali Usta","email":"%s",
                                 "password":"guclu-sifre-1x7","phoneNumber":"05391112233"}""".formatted(email)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        String owner = "Bearer " + reg.get("accessToken").asText();
        String slug = reg.get("businessSlug").asText();
        long serviceId = json.readTree(mvc.perform(post("/api/owner/services").header("Authorization", owner)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"name":"Kesim","price":300,"durationMinutes":30,"sortOrder":0}"""))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();

        LocalDate day = LocalDate.now().plusDays(2);
        if (day.getDayOfWeek() == DayOfWeek.SUNDAY) day = day.plusDays(1);
        String token = json.readTree(mvc.perform(post("/api/public/businesses/" + slug + "/appointments")
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"staffId":null,"serviceIds":[%d],"startTime":"%s",
                                 "customerName":"Veli","customerPhone":"05559998877"}""".formatted(serviceId, day.atTime(10, 0))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("manageToken").asText();

        mvc.perform(get("/api/public/appointments/" + token)).andExpect(status().isOk());

        // 29 gün önce biten randevu: hâlâ açılır
        LocalDateTime end = LocalDateTime.now().minusDays(AppointmentService.MANAGE_LINK_DAYS_AFTER_END - 1);
        jdbc.update("update appointments set start_time = ?, end_time = ? where manage_token = ?", end.minusMinutes(30), end, token);
        mvc.perform(get("/api/public/appointments/" + token)).andExpect(status().isOk());

        // 31 gün önce biten randevu: link artık "bulunamadı"
        end = LocalDateTime.now().minusDays(AppointmentService.MANAGE_LINK_DAYS_AFTER_END + 1);
        jdbc.update("update appointments set start_time = ?, end_time = ? where manage_token = ?", end.minusMinutes(30), end, token);
        mvc.perform(get("/api/public/appointments/" + token)).andExpect(status().isNotFound());
    }

    @Test
    void ipv6AyniBlokTekAnahtar() {
        assertThat(RateLimitFilter.clientKey("2001:db8:1:2:aaaa::1"))
                .isEqualTo(RateLimitFilter.clientKey("2001:db8:1:2:ffff:1:2:3"))
                .isEqualTo("v6:20010db800010002");
        assertThat(RateLimitFilter.clientKey("2001:db8:1:3::1")).isNotEqualTo(RateLimitFilter.clientKey("2001:db8:1:2::1"));
        assertThat(RateLimitFilter.clientKey("203.0.113.7")).isEqualTo("203.0.113.7");
        assertThat(RateLimitFilter.clientKey(null)).isNull();
    }
}
