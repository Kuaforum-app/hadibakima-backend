package com.bunyaminbanazili.berberrandevusistemi.social;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.spec.ECGenParameterSpec;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class AppleTokenRevokerTest {

    private KeyPair ecKeys;
    private String pemKeySingleLine;
    private HttpServer server;
    private final AtomicReference<Map<String, String>> lastTokenForm = new AtomicReference<>();
    private final AtomicReference<Map<String, String>> lastRevokeForm = new AtomicReference<>();
    private final Clock fixedClock = Clock.fixed(Instant.parse("2027-01-02T15:00:00Z"), ZoneOffset.UTC);

    @BeforeEach
    void setUp() throws Exception {
        KeyPairGenerator gen = KeyPairGenerator.getInstance("EC");
        gen.initialize(new ECGenParameterSpec("secp256r1"));
        ecKeys = gen.generateKeyPair();
        String b64 = Base64.getEncoder().encodeToString(ecKeys.getPrivate().getEncoded());
        pemKeySingleLine = "-----BEGIN PRIVATE KEY-----\\n" + b64 + "\\n-----END PRIVATE KEY-----";

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/auth/token", ex -> {
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            lastTokenForm.set(parseForm(body));
            byte[] resp = "{\"refresh_token\":\"rt-from-apple-123\",\"access_token\":\"at-1\"}".getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(200, resp.length);
            ex.getResponseBody().write(resp);
            ex.close();
        });
        server.createContext("/auth/revoke", ex -> {
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            lastRevokeForm.set(parseForm(body));
            ex.sendResponseHeaders(200, -1);
            ex.close();
        });
        server.start();
    }

    @AfterEach
    void tearDown() {
        if (server != null) server.stop(0);
    }

    private AppleTokenRevoker revoker() {
        int port = server.getAddress().getPort();
        SocialProperties props = new SocialProperties(
                List.of(),
                List.of("app.hadibakima.isletme"),
                "BUPNRR9N93",
                "KEY1234567",
                pemKeySingleLine,
                "http://127.0.0.1:" + port + "/auth/token",
                "http://127.0.0.1:" + port + "/auth/revoke"
        );
        return new AppleTokenRevoker(props, new ObjectMapper(), fixedClock);
    }

    @Test
    void client_secret_es256_ile_imzalanir_ve_alanlar_dogru() throws Exception {
        String jwt = revoker().createClientSecret("app.hadibakima.isletme");
        Jws<Claims> parsed = Jwts.parser()
                .verifyWith(ecKeys.getPublic())
                .clock(() -> java.util.Date.from(fixedClock.instant()))
                .build()
                .parseSignedClaims(jwt);
        assertThat(parsed.getHeader().getKeyId()).isEqualTo("KEY1234567");
        assertThat(parsed.getPayload().getIssuer()).isEqualTo("BUPNRR9N93");
        assertThat(parsed.getPayload().getSubject()).isEqualTo("app.hadibakima.isletme");
        assertThat(parsed.getPayload().getAudience()).containsExactly("https://appleid.apple.com");
    }

    @Test
    void authorization_code_degistirilir_ve_revoke_edilir() {
        boolean revoked = revoker().revoke("auth-code-xyz", null);
        assertThat(revoked).isTrue();
        assertThat(lastTokenForm.get())
                .containsEntry("client_id", "app.hadibakima.isletme")
                .containsEntry("code", "auth-code-xyz")
                .containsEntry("grant_type", "authorization_code");
        assertThat(lastRevokeForm.get())
                .containsEntry("client_id", "app.hadibakima.isletme")
                .containsEntry("token", "rt-from-apple-123")
                .containsEntry("token_type_hint", "refresh_token");
    }

    @Test
    void kayitli_refresh_token_dogrudan_iptal_edilir() {
        boolean revoked = revoker().revoke(null, "saved-rt-999");
        assertThat(revoked).isTrue();
        assertThat(lastTokenForm.get()).isNull();
        assertThat(lastRevokeForm.get())
                .containsEntry("token", "saved-rt-999")
                .containsEntry("token_type_hint", "refresh_token");
    }

    @Test
    void anahtar_ayarli_degilse_sessizce_atlanir() {
        AppleTokenRevoker disabled = new AppleTokenRevoker(
                SocialProperties.of(List.of(), List.of("app.hadibakima.isletme")),
                new ObjectMapper(),
                fixedClock
        );
        assertThat(disabled.isConfigured()).isFalse();
        assertThat(disabled.exchangeAuthorizationCode("abc")).isEqualTo(Optional.empty());
        assertThat(disabled.revoke("abc", "rt")).isFalse();
    }

    private static Map<String, String> parseForm(String raw) {
        Map<String, String> out = new HashMap<>();
        for (String pair : raw.split("&")) {
            int idx = pair.indexOf('=');
            if (idx > 0) {
                out.put(URLDecoder.decode(pair.substring(0, idx), StandardCharsets.UTF_8),
                        URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8));
            }
        }
        return out;
    }
}
