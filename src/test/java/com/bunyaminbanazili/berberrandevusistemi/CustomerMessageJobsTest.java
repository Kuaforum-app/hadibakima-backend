package com.bunyaminbanazili.berberrandevusistemi;

import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.CustomerMessage;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentSource;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus;
import com.bunyaminbanazili.berberrandevusistemi.notification.whatsapp.CustomerMessageJobs;
import com.bunyaminbanazili.berberrandevusistemi.notification.whatsapp.CustomerMessageSender;
import com.bunyaminbanazili.berberrandevusistemi.notification.whatsapp.ReplyPayload;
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
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Müşteri WhatsApp mesaj işleri (onay, gün hatırlatması, 2 saat hatırlatması) testleri. */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "app.email-verification-required=false",
        "app.whatsapp.enabled=true",
        "app.whatsapp.token=test-token",
        "app.whatsapp.phone-number-id=123",
        "app.whatsapp.app-secret=test-secret"
})
@Import(CustomerMessageJobsTest.FakeConfig.class)
class CustomerMessageJobsTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired CustomerMessageJobs jobs;
    @Autowired CustomerMessageSender sender;
    @Autowired CustomerMessageRepository messages;
    @Autowired AppointmentRepository appointments;
    @Autowired BusinessRepository businesses;
    @Autowired StaffRepository staffRepository;
    @Autowired FakeGateway gateway;

    Business business;
    Staff staff;
    // Uzak bir gün: diğer testlerin randevularıyla karışmasın.
    final LocalDateTime now = LocalDateTime.of(2034, 2, 14, 9, 0);

    @BeforeEach
    void setup() throws Exception {
        String admin = "Bearer " + read(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"admin@test.com\",\"password\":\"admin12345\"}"))
                .andExpect(status().isOk())).get("accessToken").asText();
        String email = "musterimesaj" + System.nanoTime() + "@test.com";
        long businessId = read(mvc.perform(post("/api/admin/businesses").header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"businessName\":\"Müşteri Mesaj Kuafor\",\"ownerFullName\":\"Ali Usta\",\"ownerEmail\":\"" + email
                        + "\",\"ownerPassword\":\"guclu-sifre-1x7\",\"ownerPhone\":\"05391112246\",\"subscriptionYears\":1}"))
                .andExpect(status().isCreated())).get("id").asLong();
        business = businesses.findById(businessId).orElseThrow();
        staff = staffRepository.findByBusinessIdOrderBySortOrderAscIdAsc(businessId).get(0);
    }

    @Test
    void onayBirKezGider() {
        Appointment a = save(now.plusDays(3), AppointmentStatus.CONFIRMED, "5391112250");

        jobs.confirmations(now);

        List<CustomerMessage> rows = rows(a);
        assertThat(rows).hasSize(1);
        CustomerMessage m = rows.get(0);
        assertThat(m.getType()).isEqualTo("CONFIRMATION");
        assertThat(m.getStatus()).isEqualTo("SENT");
        assertThat(m.getAppointmentStart()).isEqualTo(a.getStartTime());
        assertThat(m.getWaMessageId()).isNotNull().startsWith("wamid.");

        // Gateway'e giden şablonu bul
        WhatsAppTemplate sent = findLastSentTo("5391112250");
        assertThat(sent).isNotNull();
        assertThat(sent.name()).isEqualTo(CustomerMessageSender.TEMPLATE_CONFIRMATION); // "randevu_onay"
        assertThat(sent.urlButtonParam()).isEqualTo(a.getManageToken());

        // Tekrar çağrıldığında yeni kayıt oluşmaz
        jobs.confirmations(now);
        assertThat(rows(a)).hasSize(1);
    }

    @Test
    void telefonsuzVeIptalGitmez() {
        Appointment telefonsuz = save(now.plusDays(3), AppointmentStatus.CONFIRMED, null);
        Appointment iptal = save(now.plusDays(3).plusHours(1), AppointmentStatus.CANCELED, "5391112251");

        jobs.confirmations(now);

        // Her ikisi de kayıt oluşturmaz
        assertThat(rows(telefonsuz)).isEmpty();
        assertThat(rows(iptal)).isEmpty();
    }

    @Test
    void tasininca_yeniOnayGider() {
        Appointment a = save(now.plusDays(4), AppointmentStatus.CONFIRMED, "5391112252");

        jobs.confirmations(now);
        assertThat(rows(a)).hasSize(1);

        // Randevuyu 1 saat ileri taşı
        a.setStartTime(a.getStartTime().plusHours(1));
        a.setEndTime(a.getEndTime().plusHours(1));
        a = appointments.save(a);

        jobs.confirmations(now);

        List<CustomerMessage> rows = rows(a);
        assertThat(rows).hasSize(2);
        assertThat(rows).allMatch(m -> "CONFIRMATION".equals(m.getType()));
        assertThat(rows.get(0).getAppointmentStart()).isNotEqualTo(rows.get(1).getAppointmentStart());
    }

    @Test
    void gunHatirlatmasi() {
        LocalDateTime sabah = now.withHour(8).withMinute(30);
        Appointment a = save(now.withHour(14).withMinute(0), AppointmentStatus.CONFIRMED, "5391112253");

        // 08:00'den önce gitmez
        jobs.dayReminders(now.withHour(7).withMinute(30));
        assertThat(rows(a)).isEmpty();

        // 08:30'da gider
        jobs.dayReminders(sabah);
        List<CustomerMessage> rows = rows(a);
        assertThat(rows).hasSize(1);
        CustomerMessage m = rows.get(0);
        assertThat(m.getType()).isEqualTo("REMINDER_DAY");
        assertThat(m.getStatus()).isEqualTo("SENT");

        WhatsAppTemplate sent = findLastSentTo("5391112253");
        assertThat(sent).isNotNull();
        assertThat(sent.name()).isEqualTo(CustomerMessageSender.TEMPLATE_REMINDER); // "randevu_hatirlatma"

        // Aynı gün alınan randevu: CONFIRMATION kaydı varsa REMINDER_DAY gitmez
        Appointment b = save(now.withHour(15).withMinute(0), AppointmentStatus.CONFIRMED, "5391112254");
        CustomerMessage confirmation = new CustomerMessage();
        confirmation.setBusinessId(business.getId());
        confirmation.setAppointmentId(b.getId());
        confirmation.setType("CONFIRMATION");
        confirmation.setAppointmentStart(b.getStartTime());
        confirmation.setStatus("SENT");
        confirmation.setCreatedAt(now.withHour(7));
        confirmation.setUpdatedAt(now.withHour(7));
        messages.save(confirmation);

        jobs.dayReminders(sabah);
        assertThat(rows(b)).filteredOn(msg -> "REMINDER_DAY".equals(msg.getType())).isEmpty();
    }

    @Test
    void ikiSaatHatirlatmasi() {
        Appointment a = save(now.plusMinutes(115), AppointmentStatus.CONFIRMED, "5391112255");
        Appointment b = save(now.plusMinutes(118), AppointmentStatus.CONFIRMED, "5391112256");

        // b için elle REPLY kaydı (müşteri cevap vermiş sayılır)
        CustomerMessage reply = new CustomerMessage();
        reply.setBusinessId(business.getId());
        reply.setAppointmentId(b.getId());
        reply.setType("REPLY");
        reply.setAppointmentStart(b.getStartTime());
        reply.setStatus("SENT");
        reply.setCreatedAt(now);
        reply.setUpdatedAt(now);
        messages.save(reply);

        jobs.twoHourReminders(now);

        // a'ya REMINDER_2H gitmiş olmalı
        List<CustomerMessage> rowsA = rows(a);
        assertThat(rowsA).filteredOn(msg -> "REMINDER_2H".equals(msg.getType())).hasSize(1);

        // b'ye REMINDER_2H gitmemeli (REPLY var)
        List<CustomerMessage> rowsB = rows(b);
        assertThat(rowsB).filteredOn(msg -> "REMINDER_2H".equals(msg.getType())).isEmpty();

        // a'ya giden şablonun quickReplyPayloads 3 tane
        WhatsAppTemplate sent = findLastSentTo("5391112255");
        assertThat(sent).isNotNull();
        // Geliyorum, Gelemiyorum, Başka güne al + Bildirim istemiyorum
        assertThat(sent.quickReplyPayloads()).hasSize(4);
        assertThat(sent.quickReplyPayloads().get(3)).isEqualTo(ReplyPayload.OPT_OUT);

        // İlk payload parse edilebilmeli
        String firstPayload = sent.quickReplyPayloads().get(0);
        Optional<ReplyPayload.Parsed> parsed = ReplyPayload.parse("test-secret", firstPayload);
        assertThat(parsed).isPresent();
        assertThat(parsed.get().appointmentId()).isEqualTo(a.getId());
        assertThat(parsed.get().action()).isEqualTo(ReplyPayload.Action.GELIYORUM);
        assertThat(parsed.get().appointmentStart()).isEqualTo(a.getStartTime());

        // Yanlış anahtarla parse boş dönmeli
        assertThat(ReplyPayload.parse("baska-anahtar", firstPayload)).isEmpty();
    }

    /** Randevu kaydetme yardımcı metodu (telefon parametreli). */
    private Appointment save(LocalDateTime start, AppointmentStatus status, String phone) {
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

    /** Gateway'e gönderilen son şablonu telefon numarasına göre bulur. */
    private WhatsAppTemplate findLastSentTo(String phone) {
        for (int i = gateway.sent.size() - 1; i >= 0; i--) {
            WhatsAppTemplate t = gateway.sent.get(i);
            if (phone.equals(t.to())) {
                return t;
            }
        }
        return null;
    }

    private JsonNode read(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }

    /** Sahte WhatsApp Gateway: gönderilen şablonları bellekte tutar. */
    static class FakeGateway implements WhatsAppGateway {
        final List<WhatsAppTemplate> sent = new CopyOnWriteArrayList<>();

        @Override
        public Optional<String> send(WhatsAppTemplate t) {
            sent.add(t);
            return Optional.of("wamid." + sent.size() + "." + System.nanoTime());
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
}
