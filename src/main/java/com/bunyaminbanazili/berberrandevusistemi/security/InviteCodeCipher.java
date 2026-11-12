package com.bunyaminbanazili.berberrandevusistemi.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Davet kodlarını veritabanında açık tutmamak için iki işlev:
 * <ul>
 *   <li>{@link #hash}: normalize edilmiş kodu SHA-256 ile özetler. Arama (indeks) bunun üzerinden yapılır,
 *       düz metin kod hiçbir kolonda durmaz.</li>
 *   <li>{@link #encrypt} / {@link #decrypt}: sahibin bekleyen daveti tekrar paylaşabilmesi için kodu
 *       AES-256-GCM ile şifreler. Anahtar veritabanında değil, ortam değişkenindedir (app.invite-key,
 *       verilmezse jwt.secret'tan türetilir). Böylece yalnız veritabanı yedeği sızan biri kodları okuyamaz.</li>
 * </ul>
 * Not: hash tek başına yeterli değildi — 6 karakterlik kodun tüm uzayı (31^6) kaba kuvvetle çözülebilir;
 * şifreleme, anahtar olmadan geri dönüşü olanaksız kılar.
 */
@Component
public class InviteCodeCipher {

    private static final String ENC_PREFIX = "hadibakima/invite-enc/v1|";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecretKeySpec key;
    private final CodeHasher hasher;
    private final SecureRandom random = new SecureRandom();

    public InviteCodeCipher(@Value("${app.invite-key:}") String inviteKey,
                            @Value("${jwt.secret:}") String jwtSecret,
                            CodeHasher hasher) {
        String secret = inviteKey != null && !inviteKey.isBlank() ? inviteKey : jwtSecret;
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException(
                    "Davet kodu şifrelemesi için anahtar yok: app.invite-key ya da jwt.secret tanımlanmalı");
        }
        this.key = new SecretKeySpec(sha256(ENC_PREFIX + secret), "AES");
        this.hasher = hasher;
    }

    /**
     * Normalize edilmiş kodun arama anahtarı. Tuzsuz SHA-256 DEĞİL, anahtarlı HMAC: kod uzayı
     * küçük olduğu için (31^6 ≈ 887 milyon) tuzsuz özet, veritabanı yedeğiyle saatler içinde
     * kırılabilirdi. Ayrıntı: {@link CodeHasher}.
     */
    public String hash(String normalizedCode) {
        return hasher.hash(normalizedCode);
    }

    /** Kodu AES-256-GCM ile şifreler: base64(iv || şifreli metin || etiket). */
    public String encrypt(String normalizedCode) {
        try {
            byte[] iv = new byte[IV_BYTES];
            random.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] ct = c.doFinal(normalizedCode.getBytes(StandardCharsets.UTF_8));
            byte[] out = new byte[iv.length + ct.length];
            System.arraycopy(iv, 0, out, 0, iv.length);
            System.arraycopy(ct, 0, out, iv.length, ct.length);
            return Base64.getEncoder().encodeToString(out);
        } catch (Exception e) {
            throw new IllegalStateException("Davet kodu şifrelenemedi", e);
        }
    }

    /** {@link #encrypt} çıktısını çözer; anahtar değişmişse null döner (eski kod gösterilemez). */
    public String decrypt(String stored) {
        if (stored == null || stored.isBlank()) return null;
        try {
            byte[] all = Base64.getDecoder().decode(stored);
            if (all.length <= IV_BYTES) return null;
            byte[] iv = new byte[IV_BYTES];
            System.arraycopy(all, 0, iv, 0, IV_BYTES);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] pt = c.doFinal(all, IV_BYTES, all.length - IV_BYTES);
            return new String(pt, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    private static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 yok", e);
        }
    }
}
