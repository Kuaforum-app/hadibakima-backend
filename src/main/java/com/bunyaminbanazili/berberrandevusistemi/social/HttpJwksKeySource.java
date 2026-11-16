package com.bunyaminbanazili.berberrandevusistemi.social;

import io.jsonwebtoken.security.Jwk;
import io.jsonwebtoken.security.JwkSet;
import io.jsonwebtoken.security.Jwks;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.Key;
import java.security.PublicKey;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Google ve Apple'ın herkese açık imza anahtarlarını indirir ve önbellekte tutar.
 * Anahtarlar 6 saatte bir yenilenir; bilinmeyen anahtar kimliği gelirse (sağlayıcı anahtar döndürdü)
 * en fazla dakikada bir yeniden indirilir, böylece sahte {@code kid} ile sağlayıcıya yük bindirilemez.
 */
@Component
public class HttpJwksKeySource implements JwksKeySource {

    private static final Logger log = LoggerFactory.getLogger(HttpJwksKeySource.class);
    private static final Duration MAX_AGE = Duration.ofHours(6);
    private static final Duration MIN_REFETCH = Duration.ofMinutes(1);

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final Map<SocialProvider, Cached> cache = new EnumMap<>(SocialProvider.class);

    private record Cached(Map<String, PublicKey> keys, Instant fetchedAt) {
    }

    static URI uri(SocialProvider p) {
        return URI.create(p == SocialProvider.GOOGLE
                ? "https://www.googleapis.com/oauth2/v3/certs"
                : "https://appleid.apple.com/auth/keys");
    }

    @Override
    public synchronized Optional<PublicKey> key(SocialProvider provider, String keyId) {
        if (keyId == null) return Optional.empty();
        Instant now = Instant.now();
        Cached c = cache.get(provider);
        boolean stale = c == null || c.fetchedAt().plus(MAX_AGE).isBefore(now);
        boolean unknownKid = c != null && !c.keys().containsKey(keyId) && c.fetchedAt().plus(MIN_REFETCH).isBefore(now);
        if (stale || unknownKid) {
            try {
                c = new Cached(fetch(provider), now);
                cache.put(provider, c);
            } catch (Exception e) {
                log.warn("{} imza anahtarları indirilemedi: {}", provider, e.toString());
                if (c == null) return Optional.empty();
            }
        }
        return Optional.ofNullable(c.keys().get(keyId));
    }

    private Map<String, PublicKey> fetch(SocialProvider p) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(uri(p)).timeout(Duration.ofSeconds(5)).GET().build();
        HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() != 200) throw new IllegalStateException("HTTP " + res.statusCode());
        JwkSet set = Jwks.setParser().ignoreUnsupported(true).build().parse(res.body());
        Map<String, PublicKey> keys = new HashMap<>();
        for (Jwk<?> jwk : set) {
            Key k = jwk.toKey();
            if (jwk.getId() != null && k instanceof PublicKey pk) keys.put(jwk.getId(), pk);
        }
        if (keys.isEmpty()) throw new IllegalStateException("anahtar yok");
        return keys;
    }
}
