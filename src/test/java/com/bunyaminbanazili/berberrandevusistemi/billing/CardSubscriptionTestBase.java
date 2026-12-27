package com.bunyaminbanazili.berberrandevusistemi.billing;

import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.BusinessPayment;
import com.bunyaminbanazili.berberrandevusistemi.entity.CardSubscription;
import com.bunyaminbanazili.berberrandevusistemi.entity.NotificationLog;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessPaymentRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.CardSubscriptionRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.NotificationLogRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Kart aboneliği testleri için ortak kurulum ve yardımcılar. */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "app.email-verification-required=false",
        "app.iyzico.enabled=true",
        "app.iyzico.api-key=test-key",
        "app.iyzico.secret-key=test-secret",
        "app.iyzico.merchant-id=123456",
        "app.iyzico.plans.baslangic-aylik=baslangic-aylik",
        "app.iyzico.plans.baslangic-yillik=baslangic-yillik",
        "app.iyzico.plans.pro-aylik=pro-aylik",
        "app.iyzico.plans.pro-yillik=pro-yillik"
})
@Import(CardSubscriptionTestBase.ClockConfig.class)
abstract class CardSubscriptionTestBase {

    static final TestClock CLOCK = new TestClock();
    static final FakeIyzico IYZICO = new FakeIyzico(CLOCK);

    static final LocalDate DAY = LocalDate.of(2027, 3, 10);

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registry.add("app.iyzico.base-url", IYZICO::baseUrl);
    }

    @TestConfiguration
    static class ClockConfig {
        @Bean
        @Primary
        Clock testClock() {
            return CLOCK;
        }
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired CardSubscriptionRepository cards;
    @Autowired BusinessRepository businesses;
    @Autowired BusinessPaymentRepository payments;
    @Autowired NotificationLogRepository logs;
    @Autowired CardSubscriptionSync sync;

    long businessId;
    String admin;
    String owner;

    @BeforeEach
    void baseSetup() throws Exception {
        CLOCK.set(DAY.atTime(12, 0));
        IYZICO.cardWorks = true;
        IYZICO.down = false;
        IYZICO.activateFailsAfterCharge = false;
        IYZICO.resultLater = false;
        IYZICO.cancelRejected = false;
        IYZICO.failedStaysWaiting = false;

        admin = "Bearer " + read(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"admin@test.com\",\"password\":\"admin12345\"}"))
                .andExpect(status().isOk())).get("accessToken").asText();

        String email = "kartabone" + System.nanoTime() + "@test.com";
        businessId = read(mvc.perform(post("/api/admin/businesses").header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"businessName\":\"Kart Abone Kuafor\",\"ownerFullName\":\"Ali Usta\",\"ownerEmail\":\"" + email
                        + "\",\"ownerPassword\":\"guclu-sifre-1x7\",\"ownerPhone\":\"05391112244\",\"subscriptionYears\":1}"))
                .andExpect(status().isCreated())).get("id").asLong();

        owner = "Bearer " + read(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"guclu-sifre-1x7\"}"))
                .andExpect(status().isOk())).get("accessToken").asText();
    }

    void endsAt(LocalDate d, boolean trial) {
        Business b = business();
        b.setSubscriptionEndsAt(d);
        b.setTrial(trial);
        businesses.save(b);
    }

    /** Önceki testlerin işletmeleri aynı gün biter; toplu işlerin sayıları karışmasın diye durdurulur. */
    void onlyThisBusiness() {
        for (Business b : businesses.findAll()) {
            if (b.getId() != businessId && b.isActive()) {
                b.setActive(false);
                businesses.save(b);
            }
        }
    }

    Business business() {
        return businesses.findById(businessId).orElseThrow();
    }

    CardSubscription card() {
        return cards.findByBusinessIdOrderByIdDesc(businessId).stream().findFirst().orElseThrow();
    }

    ResultActions checkoutRaw(String body) throws Exception {
        return mvc.perform(post("/api/owner/card-subscription/checkout")
                .header("Authorization", owner)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    /** Geçerli kart formu gövdesi. */
    static String form(String plan, String period) {
        return "{\"plan\":\"" + plan + "\",\"period\":\"" + period + "\","
                + "\"firstName\":\"Ayşe\",\"lastName\":\"Yılmaz\",\"phone\":\"0532 123 45 67\","
                + "\"identityNumber\":\"10000000146\",\"address\":\"Kadıköy Mah. No:1\","
                + "\"city\":\"İstanbul\",\"termsAccepted\":true}";
    }

    String checkout(String plan, String period) throws Exception {
        return read(checkoutRaw(form(plan, period)).andExpect(status().isOk())).get("token").asText();
    }

    String comeBack(String token) throws Exception {
        String location = mvc.perform(post("/api/public/iyzico/callback")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("token", token))
                .andExpect(status().isSeeOther())
                .andReturn().getResponse().getHeader("Location");
        int idx = location.indexOf("sonuc=");
        return location.substring(idx + "sonuc=".length());
    }

    JsonNode state() throws Exception {
        return read(mvc.perform(get("/api/owner/card-subscription").header("Authorization", owner))
                .andExpect(status().isOk()));
    }

    long subscriptionNotices(String title) {
        return logs.findAll().stream()
                .filter(n -> businessId == n.getBusinessId()
                        && "SUBSCRIPTION".equals(n.getType())
                        && title.equals(n.getTitle()))
                .count();
    }

    List<BusinessPayment> cardPayments() {
        return payments.findByBusinessIdOrderByPaidOnDescIdDesc(businessId);
    }

    JsonNode read(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }
}
