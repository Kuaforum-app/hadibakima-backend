package com.bunyaminbanazili.berberrandevusistemi.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

/**
 * Kısa kodların (6 haneli doğrulama kodu, 6 karakterlik davet kodu) veritabanında tutulan özeti.
 *
 * <p><b>Neden düz SHA-256 değil?</b> Kod uzayı küçüktür: 6 hane = 1.000.000, davet kodu 31^6 ≈ 887
 * milyon olasılık. Tuzsuz SHA-256 ile veritabanı yedeğini ele geçiren biri tüm adayları saatler
 * içinde hesaplayıp eşleştirebilir — şifreleme yapılmış olsa bile kod ortaya çıkar. HMAC-SHA256
 * anahtar gerektirdiği için yedek tek başına işe yaramaz; anahtar uygulamada (ortam değişkeni),
 * veritabanında değildir.
 *
 * <p>Anahtar: {@code app.invite-key}; boşsa {@code jwt.secret}'tan türetilir. Karşılaştırma
 * {@link MessageDigest#isEqual} ile sabit zamanlı yapılmalıdır.
 */
@Component
public class CodeHasher {

    private static final String PREFIX = "hadibakima/code-hmac/v1|";

    private final SecretKeySpec key;

    public CodeHasher(@Value("${app.invite-key:}") String inviteKey,
                      @Value("${jwt.secret:}") String jwtSecret) {
        String secret = inviteKey != null && !inviteKey.isBlank() ? inviteKey : jwtSecret;
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException(
                    "Kod özeti için anahtar yok: app.invite-key ya da jwt.secret tanımlanmalı");
        }
        this.key = new SecretKeySpec(sha256(PREFIX + secret), "HmacSHA256");
    }

    /** Kodun anahtarlı özeti (hex). Aynı girdi her zaman aynı özeti verir; anahtarsız hesaplanamaz. */
    public String hash(String code) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            return HexFormat.of().formatHex(mac.doFinal(code.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("Kod özeti hesaplanamadı", e);
        }
    }

    /** Sabit zamanlı karşılaştırma: verilen kodun özeti beklenen özetle aynı mı? */
    public boolean matches(String code, String expectedHash) {
        if (expectedHash == null) return false;
        return MessageDigest.isEqual(
                hash(code).getBytes(StandardCharsets.UTF_8),
                expectedHash.getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 yok", e);
        }
    }
}
