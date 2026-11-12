package com.bunyaminbanazili.berberrandevusistemi;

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
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.stream.StreamSupport;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties",
        properties = {
                "app.email-verification-required=false",
                "app.rate-limit.enabled=false"
        })
class ConcurrentBookingTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    private String ownerToken;
    private String businessSlug;
    private Long businessId;
    private Long staffId;
    private Long serviceId;
    private LocalDate testDate;

    @BeforeEach
    void setup() throws Exception {
        // Benzersiz e-posta ile işletme kaydı
        String uniqueEmail = "owner-" + System.nanoTime() + "@test.com";
        String registerBody = String.format("""
                {
                    "businessName": "Test Berber",
                    "fullName": "Ahmet Owner",
                    "email": "%s",
                    "password": "guclu-sifre-1x7",
                    "phoneNumber": "05321112233"
                }
                """, uniqueEmail);

        MvcResult regResult = mvc.perform(post("/api/auth/register-business")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode reg = json.readTree(regResult.getResponse().getContentAsString());
        ownerToken = reg.get("accessToken").asText();
        businessSlug = reg.get("businessSlug").asText();
        businessId = reg.get("businessId").asLong();
        staffId = reg.get("staffId").asLong();

        // Hizmet oluştur
        String serviceBody = """
                {
                    "name": "Saç Kesimi",
                    "description": "Test hizmeti",
                    "price": 300.00,
                    "durationMinutes": 30,
                    "sortOrder": 0
                }
                """;
        MvcResult svcResult = mvc.perform(post("/api/owner/services")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(serviceBody))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode svc = json.readTree(svcResult.getResponse().getContentAsString());
        serviceId = svc.get("id").asLong();

        // Test tarihi: yarın (mesai 09:00-19:00, kapalı gün yok)
        // Yeni işletme pazar kapalı: hedef gün pazara denk gelirse pazartesiye kaydır (test haftanın gününe bağlı kalmasın)
        testDate = (LocalDate.now().plusDays(1).getDayOfWeek() == java.time.DayOfWeek.SUNDAY ? LocalDate.now().plusDays(2) : LocalDate.now().plusDays(1));
    }

    // =====================================================================
    // TEST 1: Aynı saate 20 eşzamanli manuel randevu (POST /api/panel/appointments)
    // =====================================================================
    @Test
    void ayniSaateEszamanliManuelRandevu_tekBasariliKalanlarConflict() throws Exception {
        LocalDateTime start = testDate.atTime(10, 0); // 10:00
        int threadCount = 20;
        ExecutorService executor = Executors.newFixedThreadPool(16);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(threadCount);
        List<Integer> statusCodes = Collections.synchronizedList(new ArrayList<>(threadCount));

        for (int i = 0; i < threadCount; i++) {
            final int idx = i;
            executor.submit(() -> {
                try {
                    startLatch.await();
                    String body = String.format("""
                            {
                                "staffId": %d,
                                "serviceIds": [%d],
                                "startTime": "%s",
                                "customerName": "Müşteri %d",
                                "customerPhone": "053211122%02d",
                                "note": null,
                                "durationMinutes": 30,
                                "totalPrice": null
                            }
                            """, staffId, serviceId, start.toString(), idx, idx);
                    MvcResult result = mvc.perform(post("/api/panel/appointments")
                                    .header("Authorization", "Bearer " + ownerToken)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(body))
                            .andReturn();
                    statusCodes.add(result.getResponse().getStatus());
                } catch (Exception e) {
                    statusCodes.add(500);
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        startLatch.countDown();
        boolean finished = doneLatch.await(30, TimeUnit.SECONDS);
        executor.shutdownNow();

        assertThat(finished).as("Tüm threadler 30 sn içinde bitmeli").isTrue();
        assertThat(statusCodes).hasSize(threadCount);

        long count201 = statusCodes.stream().filter(c -> c == 201).count();
        long count409 = statusCodes.stream().filter(c -> c == 409).count();
        long count5xx = statusCodes.stream().filter(c -> c >= 500).count();

        assertThat(count5xx).as("5xx hata olmamalı").isZero();
        assertThat(count201).as("Tam olarak 1 tane 201 CREATED olmalı").isEqualTo(1);
        assertThat(count409).as("Kalan 19 istek 409 CONFLICT olmalı").isEqualTo(threadCount - 1);

        // GET ile o saatte tek onaylı randevu var mı?
        MvcResult listResult = mvc.perform(get("/api/panel/appointments")
                        .header("Authorization", "Bearer " + ownerToken)
                        .param("from", testDate.toString())
                        .param("to", testDate.toString()))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode list = json.readTree(listResult.getResponse().getContentAsString());
        long confirmedAtSlot = StreamSupport.stream(list.spliterator(), false)
                .filter(n -> n.get("status").asText().equals("CONFIRMED"))
                .filter(n -> n.get("startTime").asText().startsWith(start.toLocalDate().toString()))
                .filter(n -> n.get("startTime").asText().contains("10:00"))
                .count();
        assertThat(confirmedAtSlot).as("O saatte tek onaylı randevu olmalı").isEqualTo(1);
    }

    // =====================================================================
    // TEST 2: Aynı berberin 20 farklı PENDING isteği aynı saate eşzamanlı onaylanmaya çalışılır
    // =====================================================================
    @Test
    void ayniSaateEszamanliOnay_enFazlaBirBasarili() throws Exception {
        LocalDateTime start = testDate.atTime(11, 0); // 11:00
        int pendingCount = 20;

        // Önce 20 PENDING randevu oluştur (farklı müşteriler, aynı saat)
        List<Long> appointmentIds = new ArrayList<>();
        for (int i = 0; i < pendingCount; i++) {
            String body = String.format("""
                    {
                        "staffId": null,
                        "serviceIds": [%d],
                        "startTime": "%s",
                        "customerName": "Online Müşteri %d",
                        "customerPhone": "053311122%02d",
                        "note": null
                    }
                    """, serviceId, start.toString(), i, i);
            MvcResult result = mvc.perform(post("/api/public/businesses/" + businessSlug + "/appointments")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isCreated())
                    .andReturn();
            JsonNode node = json.readTree(result.getResponse().getContentAsString());
            // manageToken ile randevuyu bulup ID'sini almak için panelden listele
            // Alternatif: manageToken ile GET /api/public/appointments/{token} -> id yok
            // Panelden listeleyip startTime ve PENDING olanları filtrele
        }

        // Panelden PENDING randevuları çek
        MvcResult listResult = mvc.perform(get("/api/panel/appointments")
                        .header("Authorization", "Bearer " + ownerToken)
                        .param("from", testDate.toString())
                        .param("to", testDate.toString()))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode all = json.readTree(listResult.getResponse().getContentAsString());
        for (JsonNode a : all) {
            if (a.get("status").asText().equals("PENDING")
                    && a.get("startTime").asText().contains("11:00")) {
                appointmentIds.add(a.get("id").asLong());
            }
        }
        assertThat(appointmentIds).hasSize(pendingCount);

        // Şimdi hepsini eşzamanlı onayla
        ExecutorService executor = Executors.newFixedThreadPool(16);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(pendingCount);
        List<Integer> statusCodes = Collections.synchronizedList(new ArrayList<>(pendingCount));

        for (Long apptId : appointmentIds) {
            executor.submit(() -> {
                try {
                    startLatch.await();
                    // "Fark etmez" istekleri berber seçilmeden onaylanamaz: sahibin kendisini ata
                    String body = "{\"durationMinutes\":30,\"startTime\":null,\"staffId\":" + staffId + ",\"totalPrice\":null}";
                    MvcResult result = mvc.perform(patch("/api/panel/appointments/" + apptId + "/approve")
                                    .header("Authorization", "Bearer " + ownerToken)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(body))
                            .andReturn();
                    statusCodes.add(result.getResponse().getStatus());
                } catch (Exception e) {
                    statusCodes.add(500);
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        startLatch.countDown();
        boolean finished = doneLatch.await(30, TimeUnit.SECONDS);
        executor.shutdownNow();

        assertThat(finished).as("Tüm threadler 30 sn içinde bitmeli").isTrue();
        assertThat(statusCodes).hasSize(pendingCount);

        long count200 = statusCodes.stream().filter(c -> c == 200).count();
        long count409 = statusCodes.stream().filter(c -> c == 409).count();
        long count5xx = statusCodes.stream().filter(c -> c >= 500).count();

        assertThat(count5xx).as("5xx hata olmamalı").isZero();
        assertThat(count200).as("En fazla 1 onay başarılı olmalı").isLessThanOrEqualTo(1);
        assertThat(count200 + count409).as("Tüm istekler 200 veya 409 olmalı").isEqualTo(pendingCount);

        // Son durum: o saatte tek CONFIRMED
        MvcResult finalList = mvc.perform(get("/api/panel/appointments")
                        .header("Authorization", "Bearer " + ownerToken)
                        .param("from", testDate.toString())
                        .param("to", testDate.toString()))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode finalAll = json.readTree(finalList.getResponse().getContentAsString());
        long confirmedAtSlot = StreamSupport.stream(finalAll.spliterator(), false)
                .filter(n -> n.get("status").asText().equals("CONFIRMED"))
                .filter(n -> n.get("startTime").asText().contains("11:00"))
                .count();
        assertThat(confirmedAtSlot).as("O saatte tek onaylı randevu kalmalı").isEqualTo(1);
    }

    // =====================================================================
    // TEST 3: 30 eşzamanlı müşteri isteği (farklı telefonlar, farklı saatler)
    // =====================================================================
    @Test
    void eszamanliMusteriIstekleri_farkliSaatler_5xxYok() throws Exception {
        int threadCount = 30;
        ExecutorService executor = Executors.newFixedThreadPool(16);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(threadCount);
        List<Integer> statusCodes = Collections.synchronizedList(new ArrayList<>(threadCount));
        List<String> manageTokens = Collections.synchronizedList(new ArrayList<>(threadCount));
        List<String> okNames = Collections.synchronizedList(new ArrayList<>(threadCount));

        for (int i = 0; i < threadCount; i++) {
            final int idx = i;
            executor.submit(() -> {
                try {
                    startLatch.await();
                    // Her istek farklı saat: 09:00, 09:30, 10:00, ... (30 dk aralık)
                    LocalTime base = LocalTime.of(9, 0);
                    LocalTime slot = base.plusMinutes((idx % 20) * 30); // 20 slot, tekrar edebilir
                    LocalDateTime start = testDate.atTime(slot);

                    String body = String.format("""
                            {
                                "staffId": null,
                                "serviceIds": [%d],
                                "startTime": "%s",
                                "customerName": "Müşteri %d",
                                "customerPhone": "053411122%02d",
                                "note": "Test notu"
                            }
                            """, serviceId, start.toString(), idx, idx);
                    MvcResult result = mvc.perform(post("/api/public/businesses/" + businessSlug + "/appointments")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(body))
                            .andReturn();
                    int status = result.getResponse().getStatus();
                    statusCodes.add(status);
                    if (status == 201) {
                        JsonNode node = json.readTree(result.getResponse().getContentAsString());
                        manageTokens.add(node.get("manageToken").asText());
                        okNames.add("Müşteri " + idx);
                    }
                } catch (Exception e) {
                    statusCodes.add(500);
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        startLatch.countDown();
        boolean finished = doneLatch.await(30, TimeUnit.SECONDS);
        executor.shutdownNow();

        assertThat(finished).as("Tüm threadler 30 sn içinde bitmeli").isTrue();
        assertThat(statusCodes).hasSize(threadCount);

        long count5xx = statusCodes.stream().filter(c -> c >= 500).count();
        long count201 = statusCodes.stream().filter(c -> c == 201).count();
        long count409 = statusCodes.stream().filter(c -> c == 409).count();

        assertThat(count5xx).as("5xx hata olmamalı").isZero();
        assertThat(count201 + count409).as("Tüm istekler 201 veya 409 olmalı (diğer 4xx olabilir ama 5xx yok)").isEqualTo(threadCount);

        // Başarılı olanların hepsi listede olmalı (panelden kontrol)
        MvcResult listResult = mvc.perform(get("/api/panel/appointments")
                        .header("Authorization", "Bearer " + ownerToken)
                        .param("from", testDate.toString())
                        .param("to", testDate.toString()))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode all = json.readTree(listResult.getResponse().getContentAsString());
        // Panel listesinde manageToken yok; başarılı isteklerin müşteri adlarıyla karşılaştır
        List<String> namesInList = StreamSupport.stream(all.spliterator(), false)
                .map(n -> n.get("customerName").asText())
                .collect(Collectors.toList());
        assertThat(namesInList).as("Başarılı her istek listede olmalı").containsAll(okNames);
        assertThat(manageTokens).hasSize(okNames.size());
    }

    // =====================================================================
    // TEST 4: Aynı randevuyu 10 thread eşzamanlı iptal etmeye çalışır
    // =====================================================================
    @Test
    void ayniRandevuEszamanliIptal_biriBasariliKalanlarHata() throws Exception {
        // Müşteri isteğiyle randevu oluştur (cevapta manageToken var; elle randevu cevabında yok)
        LocalDateTime start = testDate.atTime(14, 0);
        String createBody = "{\"staffId\":" + staffId + ",\"serviceIds\":[" + serviceId + "],\"startTime\":\""
                + start + "\",\"customerName\":\"İptal Test Müşterisi\",\"customerPhone\":\"05351112233\",\"note\":null}";
        MvcResult createResult = mvc.perform(post("/api/public/businesses/" + businessSlug + "/appointments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode created = json.readTree(createResult.getResponse().getContentAsString());
        String manageToken = created.get("manageToken").asText();

        // 10 thread ile eşzamanlı iptal
        int threadCount = 10;
        ExecutorService executor = Executors.newFixedThreadPool(16);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(threadCount);
        List<Integer> statusCodes = Collections.synchronizedList(new ArrayList<>(threadCount));

        for (int i = 0; i < threadCount; i++) {
            executor.submit(() -> {
                try {
                    startLatch.await();
                    MvcResult result = mvc.perform(post("/api/public/appointments/" + manageToken + "/cancel")
                                    .contentType(MediaType.APPLICATION_JSON))
                            .andReturn();
                    statusCodes.add(result.getResponse().getStatus());
                } catch (Exception e) {
                    statusCodes.add(500);
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        startLatch.countDown();
        boolean finished = doneLatch.await(30, TimeUnit.SECONDS);
        executor.shutdownNow();

        assertThat(finished).as("Tüm threadler 30 sn içinde bitmeli").isTrue();
        assertThat(statusCodes).hasSize(threadCount);

        long count200 = statusCodes.stream().filter(c -> c == 200).count();
        long count4xx = statusCodes.stream().filter(c -> c >= 400 && c < 500).count();
        long count5xx = statusCodes.stream().filter(c -> c >= 500).count();

        assertThat(count5xx).as("5xx hata olmamalı").isZero();
        assertThat(count200).as("Tam olarak 1 iptal başarılı olmalı").isEqualTo(1);
        assertThat(count4xx).as("Kalan 9 istek 400/409 olmalı").isEqualTo(threadCount - 1);

        // Randevu artık CANCELED olmalı
        MvcResult checkResult = mvc.perform(get("/api/public/appointments/" + manageToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode checked = json.readTree(checkResult.getResponse().getContentAsString());
        assertThat(checked.get("status").asText()).isEqualTo("CANCELED");
    }
}
