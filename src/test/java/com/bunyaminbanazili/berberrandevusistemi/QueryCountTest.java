package com.bunyaminbanazili.berberrandevusistemi;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "app.email-verification-required=false",
        "spring.jpa.properties.hibernate.generate_statistics=true",
        "app.max-active-bookings-per-phone=50"
})
class QueryCountTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired EntityManagerFactory emf;
    @Autowired JdbcTemplate jdbc;

    Statistics stats;
    String token;
    String slug;
    long serviceId;
    LocalDate day;
    long ownerStaffId;

    @BeforeEach
    void setup() throws Exception {
        stats = emf.unwrap(SessionFactory.class).getStatistics();
        stats.setStatisticsEnabled(true);

        JsonNode reg = read(mvc.perform(post("/api/auth/register-business")
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"businessName":"QueryTest Berber","fullName":"Ahmet Usta","email":"query%d@test.com",
                                 "password":"guclu-sifre-1x7","phoneNumber":"05391112233"}
                                """.formatted(System.nanoTime())))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        token = "Bearer " + reg.get("accessToken").asText();
        slug = reg.get("businessSlug").asText();

        serviceId = createService("Saç", 30);

        LocalDate d = LocalDate.now().plusDays(2);
        day = d.getDayOfWeek() == DayOfWeek.SUNDAY ? d.plusDays(1) : d;

        jdbc.update("update businesses set published = true where slug = ?", slug);

        JsonNode staffList = read(mvc.perform(get("/api/panel/staff").header("Authorization", token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        ownerStaffId = staffList.get(0).get("id").asLong();

        addAppointment(ownerStaffId, "09:00", "05320000000");
    }

    interface Call { void run() throws Exception; }

    long sql(String label, Call c) throws Exception {
        stats.clear();
        c.run();
        long n = stats.getPrepareStatementCount();
        System.out.println("[SQL] " + label + " = " + n);
        return n;
    }

    long addStaff(int i) throws Exception {
        String email = "c" + i + "-" + System.nanoTime() + "@test.com";
        JsonNode resp = read(mvc.perform(post("/api/owner/staff").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"fullName":"Calisan %d","email":"%s","password":"guclu-sifre-1x7",
                                 "phoneNumber":null,"title":null,"serviceIds":[%d]}
                                """.formatted(i, email, serviceId)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        return resp.get("id").asLong();
    }

    void addAppointment(Long staffId, String time, String phone) throws Exception {
        mvc.perform(post("/api/panel/appointments").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"staffId":%d,"serviceIds":[%d],"startTime":"%sT%s:00","customerName":"Musteri",
                                 "customerPhone":"%s","durationMinutes":30}
                                """.formatted(staffId, serviceId, day, time, phone)))
                .andExpect(status().isCreated());
    }

    long addBusiness() throws Exception {
        JsonNode reg = read(mvc.perform(post("/api/auth/register-business")
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"businessName":"QueryTest Berber %d","fullName":"Ahmet Usta","email":"querybiz%d@test.com",
                                 "password":"guclu-sifre-1x7","phoneNumber":"05391112233"}
                                """.formatted(System.nanoTime(), System.nanoTime())))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        String newSlug = reg.get("businessSlug").asText();
        jdbc.update("update businesses set published = true where slug = ?", newSlug);
        return 0L;
    }

    long createService(String name, int minutes) throws Exception {
        return read(mvc.perform(post("/api/owner/services").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"name":"%s","price":200.00,"durationMinutes":%d,"sortOrder":0}
                                """.formatted(name, minutes)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    private JsonNode read(String body) throws Exception {
        return json.readTree(body);
    }

    @Test
    void listsDoNotGrowWithStaffOrBusinesses() throws Exception {
        long beforePublicBusiness = sql("publicBusiness", () ->
                mvc.perform(get("/api/public/businesses/" + slug)).andExpect(status().isOk()));
        long beforeDirectory = sql("directory", () ->
                mvc.perform(get("/api/public/businesses")).andExpect(status().isOk()));
        long beforePanelList = sql("panelList", () ->
                mvc.perform(get("/api/panel/appointments").header("Authorization", token)
                        .param("from", day.toString()).param("to", day.toString())).andExpect(status().isOk()));
        long beforeStaffList = sql("staffList", () ->
                mvc.perform(get("/api/owner/staff").header("Authorization", token)).andExpect(status().isOk()));

        for (int i = 1; i <= 4; i++) {
            long staffId = addStaff(i);
            addAppointment(staffId, "09:00", "053200000" + i + "1");
        }
        for (int i = 0; i < 4; i++) {
            addBusiness();
        }

        long afterPublicBusiness = sql("publicBusiness", () ->
                mvc.perform(get("/api/public/businesses/" + slug)).andExpect(status().isOk()));
        long afterDirectory = sql("directory", () ->
                mvc.perform(get("/api/public/businesses")).andExpect(status().isOk()));
        long afterPanelList = sql("panelList", () ->
                mvc.perform(get("/api/panel/appointments").header("Authorization", token)
                        .param("from", day.toString()).param("to", day.toString())).andExpect(status().isOk()));
        long afterStaffList = sql("staffList", () ->
                mvc.perform(get("/api/owner/staff").header("Authorization", token)).andExpect(status().isOk()));

        assertThat(afterPublicBusiness - beforePublicBusiness).as("publicBusiness").isLessThanOrEqualTo(3);
        assertThat(afterDirectory - beforeDirectory).as("directory").isLessThanOrEqualTo(3);
        assertThat(afterPanelList - beforePanelList).as("panelList").isLessThanOrEqualTo(3);
        assertThat(afterStaffList - beforeStaffList).as("staffList").isLessThanOrEqualTo(3);
    }

    @Test
    void availabilityAndDashboardDoNotGrowWithStaff() throws Exception {
        long beforeSlots = sql("slots", () ->
                mvc.perform(get("/api/public/businesses/" + slug + "/availability")
                        .param("serviceIds", String.valueOf(serviceId)).param("date", day.toString()))
                        .andExpect(status().isOk()));
        long beforeDays = sql("days", () ->
                mvc.perform(get("/api/public/businesses/" + slug + "/availability/days")
                        .param("serviceIds", String.valueOf(serviceId)))
                        .andExpect(status().isOk()));
        long beforeDashboard = sql("dashboard", () ->
                mvc.perform(get("/api/owner/dashboard").header("Authorization", token)
                        .param("date", day.toString())).andExpect(status().isOk()));

        for (int i = 1; i <= 4; i++) {
            long staffId = addStaff(i);
            addAppointment(staffId, "09:00", "053200000" + i + "2");
        }

        long afterSlots = sql("slots", () ->
                mvc.perform(get("/api/public/businesses/" + slug + "/availability")
                        .param("serviceIds", String.valueOf(serviceId)).param("date", day.toString()))
                        .andExpect(status().isOk()));
        long afterDays = sql("days", () ->
                mvc.perform(get("/api/public/businesses/" + slug + "/availability/days")
                        .param("serviceIds", String.valueOf(serviceId)))
                        .andExpect(status().isOk()));
        long afterDashboard = sql("dashboard", () ->
                mvc.perform(get("/api/owner/dashboard").header("Authorization", token)
                        .param("date", day.toString())).andExpect(status().isOk()));

        assertThat(afterSlots - beforeSlots).as("slots").isLessThanOrEqualTo(3);
        assertThat(afterDays - beforeDays).as("days").isLessThanOrEqualTo(3);
        assertThat(afterDashboard - beforeDashboard).as("dashboard").isLessThanOrEqualTo(3);
    }
}
