package com.bunyaminbanazili.berberrandevusistemi.social;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Jwts;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.Optional;

/**
 * Apple ile Giriş (Sign in with Apple) jeton değişimi ve iptali (App Store 5.1.1(v)).
 *
 * <p>Kullanıcı hesabını sildiğinde Apple'ın {@code /auth/revoke} ucuna istek atarak uygulamayla olan
 * Apple yetkisini kapatır. Gerekli Apple anahtarı ({@code APPLE_TEAM_ID}, {@code APPLE_KEY_ID},
 * {@code APPLE_PRIVATE_KEY}) henüz tanımlanmadıysa sessizce atlanır; hesap silme işlemini engellemez.</p>
 */
@Component
public class AppleTokenRevoker {

    private static final Logger log = LoggerFactory.getLogger(AppleTokenRevoker.class);
    private static final String APPLE_AUDIENCE = "https://appleid.apple.com";
    private static final Duration TIMEOUT = Duration.ofSeconds(8);

    private final SocialProperties props;
    private final ObjectMapper json;
    private final Clock clock;
    private final HttpClient http;

    public AppleTokenRevoker(SocialProperties props, ObjectMapper json, Clock clock) {
        this.props = props;
        this.json = json;
        this.clock = clock;
        this.http = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
    }

    public boolean isConfigured() {
        return props.appleRevocationConfigured();
    }

    /**
     * iPhone'dan gelen tek kullanımlık {@code authorizationCode}'u Apple {@code /auth/token} ucuyla
     * kalıcı {@code refresh_token}'a çevirir. Hata ya da eksik ayarda boş döner (girişi engellemez).
     */
    public Optional<String> exchangeAuthorizationCode(String authorizationCode) {
        if (!isConfigured() || authorizationCode == null || authorizationCode.isBlank()) {
            return Optional.empty();
        }
        try {
            String clientId = props.appleClientId();
            String clientSecret = createClientSecret(clientId);
            String form = "client_id=" + enc(clientId)
                    + "&client_secret=" + enc(clientSecret)
                    + "&code=" + enc(authorizationCode.trim())
                    + "&grant_type=authorization_code";

            HttpRequest req = HttpRequest.newBuilder(URI.create(props.effectiveAppleTokenUrl()))
                    .timeout(TIMEOUT)
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(form))
                    .build();

            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                log.warn("Apple token değişimi başarısız: HTTP {}", resp.statusCode());
                return Optional.empty();
            }
            JsonNode body = json.readTree(resp.body());
            String refreshToken = body.path("refresh_token").asText("");
            return refreshToken.isBlank() ? Optional.empty() : Optional.of(refreshToken);
        } catch (Exception e) {
            log.warn("Apple token değişiminde hata: {}", e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Apple yetkisini iptal eder. Önce silme anında taze gelen {@code authorizationCode} varsa onu
     * çevirip iptal eder; yoksa kayıtta saklanan {@code storedRefreshToken}'ı iptal eder.
     */
    public boolean revoke(String authorizationCode, String storedRefreshToken) {
        if (!isConfigured()) {
            log.debug("Apple jeton iptali atlandı: APPLE_TEAM_ID/KEY_ID/PRIVATE_KEY ayarlı değil");
            return false;
        }
        String tokenToRevoke = null;
        if (authorizationCode != null && !authorizationCode.isBlank()) {
            tokenToRevoke = exchangeAuthorizationCode(authorizationCode).orElse(null);
        }
        if ((tokenToRevoke == null || tokenToRevoke.isBlank())
                && storedRefreshToken != null && !storedRefreshToken.isBlank()) {
            tokenToRevoke = storedRefreshToken.trim();
        }
        if (tokenToRevoke == null || tokenToRevoke.isBlank()) {
            return false;
        }
        try {
            String clientId = props.appleClientId();
            String clientSecret = createClientSecret(clientId);
            String form = "client_id=" + enc(clientId)
                    + "&client_secret=" + enc(clientSecret)
                    + "&token=" + enc(tokenToRevoke)
                    + "&token_type_hint=refresh_token";

            HttpRequest req = HttpRequest.newBuilder(URI.create(props.effectiveAppleRevokeUrl()))
                    .timeout(TIMEOUT)
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(form))
                    .build();

            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                log.info("Apple Sign-In jetonu iptal edildi");
                return true;
            }
            log.warn("Apple jeton iptali başarısız: HTTP {}", resp.statusCode());
            return false;
        } catch (Exception e) {
            log.warn("Apple jeton iptalinde hata: {}", e.getMessage());
            return false;
        }
    }

    /** Apple'ın istediği kısa ömürlü ES256 client_secret JWT'sini üretir. */
    String createClientSecret(String clientId) throws Exception {
        PrivateKey privateKey = parseEcPrivateKey(props.applePrivateKey());
        Instant now = Instant.now(clock);
        return Jwts.builder()
                .header().keyId(props.appleKeyId().trim()).and()
                .issuer(props.appleTeamId().trim())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(300)))
                .audience().add(APPLE_AUDIENCE).and()
                .subject(clientId)
                .signWith(privateKey, Jwts.SIG.ES256)
                .compact();
    }

    private static PrivateKey parseEcPrivateKey(String rawPem) throws Exception {
        String normalized = rawPem
                .replace("\\n", "\n")
                .replace("-----BEGIN PRIVATE KEY-----", "")
                .replace("-----END PRIVATE KEY-----", "")
                .replaceAll("\\s+", "");
        byte[] der = Base64.getDecoder().decode(normalized);
        return KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(der));
    }

    private static String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
