package com.bunyaminbanazili.berberrandevusistemi.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;

@Service
public class AdminTotpService {

    private final byte[] key;
    private final Clock clock;
    private final boolean enabled;
    private long lastUsedStep = -1L;

    public AdminTotpService(@Value("${app.admin.totp-secret:}") String secretBase32, Clock clock) {
        this.clock = clock;
        String normalized = secretBase32 == null ? "" : secretBase32.replaceAll("\\s+", "").toUpperCase();
        if (normalized.isEmpty()) {
            this.enabled = false;
            this.key = new byte[0];
        } else {
            this.enabled = true;
            this.key = base32Decode(normalized);
        }
    }

    public boolean enabled() {
        return enabled;
    }

    public synchronized boolean verify(String code) {
        if (!enabled) {
            return true;
        }
        if (code == null) {
            return false;
        }
        String normalizedCode = code.replaceAll("\\s+", "");
        if (!normalizedCode.matches("\\d{6}")) {
            return false;
        }
        int expectedCode = Integer.parseInt(normalizedCode);

        long t = clock.millis() / 1000 / 30;
        for (long step = t - 1; step <= t + 1; step++) {
            int hotp = hotp(key, step);
            if (hotp == expectedCode) {
                if (step > lastUsedStep) {
                    lastUsedStep = step;
                    return true;
                }
                return false;
            }
        }
        return false;
    }

    private static int hotp(byte[] key, long counter) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(key, "HmacSHA1"));
            byte[] counterBytes = new byte[8];
            for (int i = 7; i >= 0; i--) {
                counterBytes[i] = (byte) (counter & 0xFF);
                counter >>= 8;
            }
            byte[] hash = mac.doFinal(counterBytes);
            int offset = hash[hash.length - 1] & 0xF;
            int binary = ((hash[offset] & 0x7F) << 24)
                    | ((hash[offset + 1] & 0xFF) << 16)
                    | ((hash[offset + 2] & 0xFF) << 8)
                    | (hash[offset + 3] & 0xFF);
            int otp = binary % 1_000_000;
            return otp;
        } catch (Exception e) {
            throw new IllegalStateException("TOTP hesaplama hatası", e);
        }
    }

    static byte[] base32Decode(String s) {
        String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
        StringBuilder bits = new StringBuilder();
        for (char c : s.toCharArray()) {
            if (c == '=') {
                continue;
            }
            int idx = alphabet.indexOf(c);
            if (idx < 0) {
                throw new IllegalStateException("ADMIN_TOTP_SECRET Base32 değil");
            }
            bits.append(String.format("%5s", Integer.toBinaryString(idx)).replace(' ', '0'));
        }
        int byteCount = bits.length() / 8;
        byte[] result = new byte[byteCount];
        for (int i = 0; i < byteCount; i++) {
            String byteStr = bits.substring(i * 8, i * 8 + 8);
            result[i] = (byte) Integer.parseInt(byteStr, 2);
        }
        return result;
    }
}
