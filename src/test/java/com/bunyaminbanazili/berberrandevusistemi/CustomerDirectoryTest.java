package com.bunyaminbanazili.berberrandevusistemi;

import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentSource;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus;
import com.bunyaminbanazili.berberrandevusistemi.repository.AppointmentRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.StaffRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties",
        properties = "app.email-verification-required=false")
class CustomerDirectoryTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Autowired
    AppointmentRepository appointmentRepository;

    @Autowired
    BusinessRepository businessRepository;

    @Autowired
    StaffRepository staffRepository;

    @Test
    void upsertAndDirectoryAndDetailWithAnalytics() throws Exception {
        long n = System.nanoTime();
        String regBody = "{\"businessName\":\"Musteri Test " + n + "\",\"fullName\":\"Ali Veli\","
                + "\"email\":\"ali" + n + "@test.com\",\"password\":\"musteri-test-sifre-9\","
                + "\"phoneNumber\":\"05391110000\",\"category\":\"KUAFOR\",\"audience\":\"ERKEK\"}";
        JsonNode reg = read(mvc.perform(post("/api/auth/register-business")
                .contentType(MediaType.APPLICATION_JSON).content(regBody))
                .andExpect(status().isCreated()).andReturn()
                .getResponse().getContentAsString(StandardCharsets.UTF_8));
        String token = reg.get("accessToken").asText();

        // Müşteri kaydet (upsert)
        String upsertBody = "{\"phone\":\"0532 111 22 33\",\"fullName\":\"Ahmet Yılmaz\",\"note\":\"VIP müşteri\"}";
        mvc.perform(put("/api/panel/customers")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content(upsertBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Ahmet Yılmaz"))
                .andExpect(jsonPath("$.note").value("VIP müşteri"));

        // Randevuları doğrudan ekle
        Business business = businessRepository.findAll().stream()
                .filter(b -> b.getName().equals("Musteri Test " + n))
                .findFirst().orElseThrow();
        Staff staff = staffRepository.findByBusinessIdOrderBySortOrderAscIdAsc(business.getId()).get(0);
        String phone = "5321112233";

        // 3 COMPLETED: 60, 30, 10 gün önce
        createAppointment(business, staff, "Ahmet Yılmaz", phone,
                LocalDateTime.now().minusDays(60), AppointmentStatus.COMPLETED);
        createAppointment(business, staff, "Ahmet Yılmaz", phone,
                LocalDateTime.now().minusDays(30), AppointmentStatus.COMPLETED);
        createAppointment(business, staff, "Ahmet Yılmaz", phone,
                LocalDateTime.now().minusDays(10), AppointmentStatus.COMPLETED);

        // 1 CONFIRMED: yarın
        createAppointment(business, staff, "Ahmet Yılmaz", phone,
                LocalDateTime.now().plusDays(1), AppointmentStatus.CONFIRMED);

        // Directory kontrolü
        String dirBody = mvc.perform(get("/api/panel/customers/directory")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode dir = read(dirBody);

        JsonNode customer = null;
        for (JsonNode item : dir) {
            if ("5321112233".equals(item.get("phone").asText())) {
                customer = item;
                break;
            }
        }
        assertThat(customer).isNotNull();
        assertThat(customer.get("completedCount").asInt()).isEqualTo(3);
        assertThat(customer.get("avgIntervalDays").asInt()).isBetween(24, 26);
        assertThat(customer.get("score").asInt()).isGreaterThanOrEqualTo(80);
        assertThat(customer.get("segment").asText()).isEqualTo("GUCLU");
        assertThat(customer.get("nextAppointmentId").isNull()).isFalse();
        assertThat(customer.get("nextAppointmentManageUrl").isNull()).isFalse();

        // Detail kontrolü
        String detailBody = mvc.perform(get("/api/panel/customers/detail")
                        .param("phone", "5321112233")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode detail = read(detailBody);
        assertThat(detail.get("appointments").size()).isEqualTo(4);
    }

    @Test
    void tenantIsolationBetweenBusinesses() throws Exception {
        long n = System.nanoTime();

        // 1. işletme
        String reg1 = "{\"businessName\":\"Isletme A " + n + "\",\"fullName\":\"Ali Veli\","
                + "\"email\":\"aliA" + n + "@test.com\",\"password\":\"musteri-test-sifre-9\","
                + "\"phoneNumber\":\"05391110001\",\"category\":\"KUAFOR\",\"audience\":\"ERKEK\"}";
        JsonNode r1 = read(mvc.perform(post("/api/auth/register-business")
                .contentType(MediaType.APPLICATION_JSON).content(reg1))
                .andExpect(status().isCreated()).andReturn()
                .getResponse().getContentAsString(StandardCharsets.UTF_8));
        String token1 = r1.get("accessToken").asText();

        // 1. işletmeye müşteri kaydet
        String upsertBody = "{\"phone\":\"0532 111 22 33\",\"fullName\":\"Ahmet Yılmaz\",\"note\":null}";
        mvc.perform(put("/api/panel/customers")
                .header("Authorization", "Bearer " + token1)
                .contentType(MediaType.APPLICATION_JSON).content(upsertBody))
                .andExpect(status().isOk());

        // 2. işletme
        String reg2 = "{\"businessName\":\"Isletme B " + n + "\",\"fullName\":\"Ayşe Yılmaz\","
                + "\"email\":\"aliB" + n + "@test.com\",\"password\":\"musteri-test-sifre-9\","
                + "\"phoneNumber\":\"05391110002\",\"category\":\"KUAFOR\",\"audience\":\"KADIN\"}";
        JsonNode r2 = read(mvc.perform(post("/api/auth/register-business")
                .contentType(MediaType.APPLICATION_JSON).content(reg2))
                .andExpect(status().isCreated()).andReturn()
                .getResponse().getContentAsString(StandardCharsets.UTF_8));
        String token2 = r2.get("accessToken").asText();

        // 2. işletme directory'sinde 1. işletmenin müşterisi görünmemeli
        String dirBody = mvc.perform(get("/api/panel/customers/directory")
                        .header("Authorization", "Bearer " + token2))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode dir = read(dirBody);
        for (JsonNode item : dir) {
            assertThat(item.get("phone").asText()).isNotEqualTo("5321112233");
        }

        // 2. işletme detail → 404
        mvc.perform(get("/api/panel/customers/detail")
                        .param("phone", "5321112233")
                        .header("Authorization", "Bearer " + token2))
                .andExpect(status().isNotFound());
    }

    @Test
    void overdueAndNoShowFiltersAndDelete() throws Exception {
        long n = System.nanoTime();
        String regBody = "{\"businessName\":\"Filtre Test " + n + "\",\"fullName\":\"Ali Veli\","
                + "\"email\":\"aliF" + n + "@test.com\",\"password\":\"musteri-test-sifre-9\","
                + "\"phoneNumber\":\"05391110003\",\"category\":\"KUAFOR\",\"audience\":\"ERKEK\"}";
        JsonNode reg = read(mvc.perform(post("/api/auth/register-business")
                .contentType(MediaType.APPLICATION_JSON).content(regBody))
                .andExpect(status().isCreated()).andReturn()
                .getResponse().getContentAsString(StandardCharsets.UTF_8));
        String token = reg.get("accessToken").asText();

        Business business = businessRepository.findAll().stream()
                .filter(b -> b.getName().equals("Filtre Test " + n))
                .findFirst().orElseThrow();
        Staff staff = staffRepository.findByBusinessIdOrderBySortOrderAscIdAsc(business.getId()).get(0);

        // DUE müşteri: 2 COMPLETED 30 gün arayla, sonuncusu 25 gün önce → expectedNext = 5 gün sonra → overdueDays = -5
        String duePhone = "5322223344";
        createAppointment(business, staff, "Geciken Müşteri", duePhone,
                LocalDateTime.now().minusDays(55), AppointmentStatus.COMPLETED);
        createAppointment(business, staff, "Geciken Müşteri", duePhone,
                LocalDateTime.now().minusDays(25), AppointmentStatus.COMPLETED);

        // NO_SHOW müşteri: 2 NO_SHOW → segment RISKLI
        String noShowPhone = "5323334455";
        createAppointment(business, staff, "Gelmedi Müşteri", noShowPhone,
                LocalDateTime.now().minusDays(20), AppointmentStatus.NO_SHOW);
        createAppointment(business, staff, "Gelmedi Müşteri", noShowPhone,
                LocalDateTime.now().minusDays(10), AppointmentStatus.NO_SHOW);

        // DUE filtresi
        String dueBody = mvc.perform(get("/api/panel/customers/directory")
                        .param("filter", "DUE")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode dueDir = read(dueBody);
        boolean dueFound = false;
        for (JsonNode item : dueDir) {
            if (duePhone.equals(item.get("phone").asText())) {
                dueFound = true;
                assertThat(item.get("overdueDays").asInt()).isGreaterThanOrEqualTo(-7);
                break;
            }
        }
        assertThat(dueFound).isTrue();

        // NO_SHOW filtresi
        String nsBody = mvc.perform(get("/api/panel/customers/directory")
                        .param("filter", "NO_SHOW")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode nsDir = read(nsBody);
        boolean nsFound = false;
        for (JsonNode item : nsDir) {
            if (noShowPhone.equals(item.get("phone").asText())) {
                nsFound = true;
                assertThat(item.get("noShowCount").asInt()).isGreaterThan(0);
                assertThat(item.get("segment").asText()).isEqualTo("RISKLI");
                break;
            }
        }
        assertThat(nsFound).isTrue();

        // DELETE
        mvc.perform(delete("/api/panel/customers")
                        .param("phone", duePhone)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());
    }

    private void createAppointment(Business business, Staff staff, String customerName,
                                   String phone, LocalDateTime startTime, AppointmentStatus status) {
        Appointment a = new Appointment();
        a.setBusiness(business);
        a.setStaff(staff);
        a.setCustomerName(customerName);
        a.setCustomerPhone(phone);
        a.setStartTime(startTime);
        a.setEndTime(startTime.plusMinutes(30));
        a.setDurationMinutes(30);
        a.setTotalPrice(new BigDecimal("150.00"));
        a.setStatus(status);
        a.setSource(AppointmentSource.MANUAL);
        a.setManageToken(UUID.randomUUID().toString());
        a.setServices(new ArrayList<>());
        appointmentRepository.save(a);
    }

    private JsonNode read(String s) throws Exception {
        return json.readTree(s);
    }
}
