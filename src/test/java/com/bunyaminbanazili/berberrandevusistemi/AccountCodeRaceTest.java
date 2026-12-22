package com.bunyaminbanazili.berberrandevusistemi;

import com.bunyaminbanazili.berberrandevusistemi.security.CodeHasher;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mockingDetails;

/** Eşzamanlı yanlış kodlar 5 deneme sınırını aşamaz: kodla karşılaştırılan tahmin tam 5 olmalı. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AccountCodeRaceTest {

    @LocalServerPort
    int port;
    @MockitoSpyBean
    CodeHasher hasher;

    private final HttpClient client = HttpClient.newHttpClient();

    private int post(String path, String body) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString()).statusCode();
    }

    @Test
    void ayniAndaKirkYanlisKodYalnizBesKezKarsilastirilir() throws Exception {
        String email = "yaris-" + UUID.randomUUID().toString().substring(0, 8) + "@ornek.com";
        assertThat(post("/api/auth/register-business", "{\"businessName\":\"Yarış Salon\",\"fullName\":\"Test Usta\",\"email\":\""
                + email + "\",\"password\":\"guclu-sifre-1x7\",\"phoneNumber\":\"05391112255\"}")).isEqualTo(201);
        assertThat(post("/api/auth/forgot-password", "{\"email\":\"" + email + "\"}")).isEqualTo(204);
        clearInvocations(hasher);

        ExecutorService pool = Executors.newFixedThreadPool(40);
        try {
            CountDownLatch go = new CountDownLatch(1);
            List<Future<Integer>> results = new ArrayList<>();
            for (int i = 0; i < 40; i++) {
                // Harf içeren kod biçim denetiminde elenir; 6 rakam gerekir
                results.add(pool.submit(() -> {
                    go.await();
                    return post("/api/auth/verify-reset-code", "{\"email\":\"" + email + "\",\"code\":\"000000\"}");
                }));
            }
            go.countDown();
            for (Future<Integer> r : results) assertThat(r.get(30, TimeUnit.SECONDS)).isEqualTo(400);
        } finally {
            pool.shutdownNow();
        }

        long compared = mockingDetails(hasher).getInvocations().stream()
                .filter(v -> v.getMethod().getName().equals("matches")).count();
        assertThat(compared).isEqualTo(5);
    }
}
