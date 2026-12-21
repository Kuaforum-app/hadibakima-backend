package com.bunyaminbanazili.berberrandevusistemi;

import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.CustomerMessage;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentSource;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus;
import com.bunyaminbanazili.berberrandevusistemi.enums.SubscriptionPlan;
import com.bunyaminbanazili.berberrandevusistemi.notification.RequestJobs;
import com.bunyaminbanazili.berberrandevusistemi.notification.whatsapp.CustomerMessageJobs;
import com.bunyaminbanazili.berberrandevusistemi.notification.whatsapp.WhatsAppGateway;
import com.bunyaminbanazili.berberrandevusistemi.notification.whatsapp.WhatsAppTemplate;
import com.bunyaminbanazili.berberrandevusistemi.repository.AppointmentRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.CustomerMessageRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.StaffRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** WhatsApp paket (BASLANGIC/PRO) davranış testleri. */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "app.email-verification-required=false",
        "app.whatsapp.enabled=true",
        "app.whatsapp.token=test-token",
        "app.whatsapp.phone-number-id=123",
        "app.whatsapp.app-secret=test-secret",
        "app.whatsapp.verify-token=dogrula-123"
})
@Import(WhatsAppPlanTest.FakeConfig.class)
class WhatsAppPlanTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired CustomerMessageRepository messages;
    @Autowired AppointmentRepository appointments;
    @Autowired BusinessRepository businesses;
    @Autowired StaffRepository staffRepository;
    @Autowired CustomerMessageJobs jobs;
    @Autowired FakeGateway gateway;
    @Autowired RequestJobs requestJobs;

    Business business;
    Staff staff;
    String owner;

    @BeforeEach
    void setup() throws Exception {
        String admin = "Bearer " + read(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"admin@test.com\",\"password\":\"admin12345\"}"))
                .andExpect(status().isOk())).get("accessToken").asText();
        String email = "wpplantest" + System.nanoTime() + "@test.com";
        long businessId = read(mvc.perform(post("/api/admin/businesses").header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"businessName\":\"WS Plan Test\",\"ownerFullName\":\"Ali Usta\",\"ownerEmail\":\"" + email
                        + "\",\"ownerPassword\":\"guclu-sifre-1x7\",\"ownerPhone\":\"05391112246\",\"subscriptionYears\":1}"))
                .andExpect(status().isCreated())).get("id").asLong();
        business = businesses.findById(businessId).orElseThrow();
        staff = staffRepository.findByBusinessIdOrderBySortOrderAscIdAsc(businessId).get(0);

        owner = "Bearer " + read(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"guclu-sifre-1x7\"}"))
                .andExpect(status().isOk())).get("accessToken").asText();
    }

    /** Her test kendi gününü kullanır ki pencereler karışmasın. */
    private LocalDateTime gun(int n) {
        return LocalDateTime.of(2035, 3, n, 9, 0);
    }

    /** Randevu kaydetme yardımcı metodu (telefon parametreli). */
    private Appointment save(LocalDateTime start, AppointmentStatus status, String phone) {
        business = businesses.findById(business.getId()).orElseThrow();
        Appointment a = new Appointment();
        a.setBusiness(business);
        a.setStaff(staff);
        a.setCustomerName("Mehmet Kaya");
        a.setCustomerPhone(phone);
        a.setStartTime(start.truncatedTo(ChronoUnit.MINUTES));
        a.setEndTime(start.plusMinutes(30));
        a.setDurationMinutes(30);
        a.setTotalPrice(new BigDecimal("300"));
        a.setStatus(status);
        a.setSource(AppointmentSource.MANUAL);
        a.setManageToken(UUID.randomUUID().toString().replace("-", ""));
        return appointments.save(a);
    }

    /** Belirli bir randevuya ait customer_messages satırlarını getirir. */
    private List<CustomerMessage> rows(Appointment a) {
        return messages.findAll().stream()
                .filter(m -> a.getId().equals(m.getAppointmentId()))
                .toList();
    }

    private JsonNode read(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }

    /** Sahte WhatsApp Gateway: gönderilen şablonları ve metinleri bellekte tutar. */
    static class FakeGateway implements WhatsAppGateway {
        final List<WhatsAppTemplate> sent = new CopyOnWriteArrayList<>();
        final List<String[]> texts = new CopyOnWriteArrayList<>();

        @Override
        public java.util.Optional<String> send(WhatsAppTemplate t) {
            sent.add(t);
            return java.util.Optional.of("wamid." + sent.size() + "." + System.nanoTime());
        }

        @Override
        public java.util.Optional<String> sendText(String to, String body) {
            texts.add(new String[]{to, body});
            return java.util.Optional.of("wamid.t" + texts.size());
        }
    }

    @TestConfiguration
    static class FakeConfig {
        @Bean
        @Primary
        FakeGateway fakeGateway() {
            return new FakeGateway();
        }
    }

    @Test
    void baslangicta_otomatikGitmez() throws Exception {
        business.setPlan(SubscriptionPlan.BASLANGIC);
        business = businesses.save(business);

        LocalDateTime now = gun(1);
        Appointment a = save(now.plusDays(2), AppointmentStatus.CONFIRMED, "5391113300");

        jobs.confirmations(now);

        List<CustomerMessage> rows = rows(a);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).getStatus()).isEqualTo("SKIPPED");
        assertThat(rows.get(0).getError()).contains("paket");
        assertThat(gateway.sent).noneMatch(tpl -> "5391113300".equals(tpl.to()));

        String pub = mvc.perform(get("/api/public/businesses/" + business.getSlug()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(json.readTree(pub).get("whatsappMessages").asBoolean()).isFalse();
    }

    @Test
    void baslangicta_personelHatirlatmasiGider() throws Exception {
        business.setPlan(SubscriptionPlan.BASLANGIC);
        business = businesses.save(business);

        LocalDateTime now = gun(2);
        save(now.plusMinutes(115), AppointmentStatus.CONFIRMED, "5391113301");

        int sent = requestJobs.remindUpcoming(now);
        assertThat(sent).isEqualTo(1);
    }

    @Test
    void proda_personelHatirlatmasiGitmez() throws Exception {
        // Admin oluşturduğu işletme varsayılan PRO'dur; tekrar ayarla
        business.setPlan(SubscriptionPlan.PRO);
        business = businesses.save(business);

        LocalDateTime now = gun(3);
        Appointment a = save(now.plusMinutes(115), AppointmentStatus.CONFIRMED, "5391113302");

        int sent = requestJobs.remindUpcoming(now);
        assertThat(sent).isEqualTo(0);

        Appointment refreshed = appointments.findById(a.getId()).orElseThrow();
        assertThat(refreshed.getStaffReminderFor()).isEqualTo(a.getStartTime());

        // Tekrar çağrıldığında yine 0 (tekrar denenmez)
        int sentAgain = requestJobs.remindUpcoming(now);
        assertThat(sentAgain).isEqualTo(0);
    }

    @Test
    void proda_basarisizGonderimdeEskiYol() throws Exception {
        business.setPlan(SubscriptionPlan.PRO);
        business = businesses.save(business);

        LocalDateTime now = gun(4);
        Appointment a = save(now.plusMinutes(115), AppointmentStatus.CONFIRMED, "5391113303");

        // Elle FAILED customer_message kaydet (bu saat için gönderim başarısız olmuş gibi)
        CustomerMessage failed = new CustomerMessage();
        failed.setBusinessId(business.getId());
        failed.setAppointmentId(a.getId());
        failed.setType("REMINDER_DAY");
        failed.setAppointmentStart(a.getStartTime());
        failed.setStatus("FAILED");
        failed.setError("gönderilemedi");
        failed.setCreatedAt(now);
        failed.setUpdatedAt(now);
        messages.save(failed);

        int sent = requestJobs.remindUpcoming(now);
        assertThat(sent).isEqualTo(1);
    }

    @Test
    void proda_eskiIsletmeAyariOkunmaz() throws Exception {
        business.setPlan(SubscriptionPlan.PRO);
        business.setWhatsappEnabled(false);
        business = businesses.save(business);

        LocalDateTime now = gun(5);
        save(now.plusMinutes(115), AppointmentStatus.CONFIRMED, "5391113304");

        // Eski işletme ayarı (whatsapp_enabled=false) artık okunmaz, 20 Ara
        int sent = requestJobs.remindUpcoming(now);
        assertThat(sent).isEqualTo(0);
    }
}
