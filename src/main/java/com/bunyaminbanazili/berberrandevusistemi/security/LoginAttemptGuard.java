package com.bunyaminbanazili.berberrandevusistemi.security;

import com.bunyaminbanazili.berberrandevusistemi.exception.TooManyRequestsException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

@Component
public class LoginAttemptGuard {

    private static final int MAX_ATTEMPTS_PER_IP = 5;
    private static final int MAX_ATTEMPTS_GLOBAL = 30;
    private static final long WINDOW_MILLIS = 15 * 60 * 1000L; // 15 dakika
    private static final long LOCK_MILLIS = 15 * 60 * 1000L;   // 15 dakika kilit
    private static final int CLEANUP_INTERVAL = 1000;
    private static final String UNKNOWN_IP = "unknown";
    private static final String IP_KEY_PREFIX = "ip|";
    private static final String GLOBAL_KEY_PREFIX = "global|";
    private static final String DELIMITER = "|";

    private final Clock clock;
    private final boolean enabled;
    private final Map<String, AttemptRecord> attempts = new ConcurrentHashMap<>();
    private final AtomicInteger callCounter = new AtomicInteger(0);

    public LoginAttemptGuard(Clock clock,
                             @Value("${app.rate-limit.enabled:true}") boolean enabled) {
        this.clock = clock;
        this.enabled = enabled;
    }

    // Eski imzalar - yeni metotları ip=null ile çağırır
    public void checkAllowed(String email) {
        checkAllowed(email, null);
    }

    public void recordFailure(String email) {
        recordFailure(email, null);
    }

    public void recordSuccess(String email) {
        recordSuccess(email, null);
    }

    // Yeni imzalar
    public void checkAllowed(String email, String ip) {
        if (!enabled) return;

        String normalizedEmail = normalizeEmail(email);
        String normalizedIp = normalizeIp(ip);
        long now = clock.millis();

        // IP bazlı kilit kontrolü
        String ipKey = makeIpKey(normalizedEmail, normalizedIp);
        AttemptRecord ipRecord = attempts.get(ipKey);
        if (ipRecord != null && ipRecord.lockedUntil > now) {
            long remainingMillis = ipRecord.lockedUntil - now;
            long minutes = (remainingMillis + 59_999L) / 60_000L;
            if (minutes < 1) minutes = 1;
            throw new TooManyRequestsException("Çok fazla hatalı giriş denemesi. " + minutes + " dakika sonra tekrar dene ya da \"Şifremi unuttum\" ile şifreni yenileyip hemen gir.");
        }

        // Global (sadece e-posta) kilit kontrolü
        String globalKey = makeGlobalKey(normalizedEmail);
        AttemptRecord globalRecord = attempts.get(globalKey);
        if (globalRecord != null && globalRecord.lockedUntil > now) {
            long remainingMillis = globalRecord.lockedUntil - now;
            long minutes = (remainingMillis + 59_999L) / 60_000L;
            if (minutes < 1) minutes = 1;
            throw new TooManyRequestsException("Çok fazla hatalı giriş denemesi. " + minutes + " dakika sonra tekrar dene ya da \"Şifremi unuttum\" ile şifreni yenileyip hemen gir.");
        }

        // Süresi dolmuş kilitleri temizle
        if (ipRecord != null && ipRecord.lockedUntil > 0 && ipRecord.lockedUntil <= now) {
            attempts.remove(ipKey);
        }
        if (globalRecord != null && globalRecord.lockedUntil > 0 && globalRecord.lockedUntil <= now) {
            attempts.remove(globalKey);
        }
    }

    public void recordFailure(String email, String ip) {
        if (!enabled) return;

        String normalizedEmail = normalizeEmail(email);
        String normalizedIp = normalizeIp(ip);
        long now = clock.millis();

        // IP bazlı sayaç
        String ipKey = makeIpKey(normalizedEmail, normalizedIp);
        attempts.compute(ipKey, (k, existing) -> {
            if (existing == null) {
                return new AttemptRecord(1, 0, now);
            }
            if (now - existing.windowStart >= WINDOW_MILLIS) {
                return new AttemptRecord(1, 0, now);
            }
            int newCount = existing.count + 1;
            long lockedUntil = existing.lockedUntil;
            if (newCount >= MAX_ATTEMPTS_PER_IP && lockedUntil == 0) {
                lockedUntil = now + LOCK_MILLIS;
            }
            return new AttemptRecord(newCount, lockedUntil, existing.windowStart);
        });

        // Global (sadece e-posta) sayaç
        String globalKey = makeGlobalKey(normalizedEmail);
        attempts.compute(globalKey, (k, existing) -> {
            if (existing == null) {
                return new AttemptRecord(1, 0, now);
            }
            if (now - existing.windowStart >= WINDOW_MILLIS) {
                return new AttemptRecord(1, 0, now);
            }
            int newCount = existing.count + 1;
            long lockedUntil = existing.lockedUntil;
            if (newCount >= MAX_ATTEMPTS_GLOBAL && lockedUntil == 0) {
                lockedUntil = now + LOCK_MILLIS;
            }
            return new AttemptRecord(newCount, lockedUntil, existing.windowStart);
        });

        maybeCleanup();
    }

    public void recordSuccess(String email, String ip) {
        if (!enabled) return;

        String normalizedEmail = normalizeEmail(email);
        String normalizedIp = normalizeIp(ip);

        // Sadece IP bazlı kaydı sil, global sayaç silinmez
        String ipKey = makeIpKey(normalizedEmail, normalizedIp);
        attempts.remove(ipKey);
    }

    public void reset(String email) {
        if (!enabled) return;

        String normalizedEmail = normalizeEmail(email);
        String globalKey = makeGlobalKey(normalizedEmail);
        attempts.remove(globalKey);

        // Tüm IP'ler için bu e-postaya ait kayıtları sil
        String ipPrefix = IP_KEY_PREFIX + normalizedEmail + DELIMITER;
        attempts.entrySet().removeIf(entry -> entry.getKey().startsWith(ipPrefix));
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private String normalizeIp(String ip) {
        if (ip == null || ip.isBlank()) {
            return UNKNOWN_IP;
        }
        return ip.trim();
    }

    private String makeIpKey(String email, String ip) {
        return IP_KEY_PREFIX + email + DELIMITER + ip;
    }

    private String makeGlobalKey(String email) {
        return GLOBAL_KEY_PREFIX + email;
    }

    private void maybeCleanup() {
        if (callCounter.incrementAndGet() % CLEANUP_INTERVAL != 0) {
            return;
        }
        long now = clock.millis();
        long maxAge = Math.max(WINDOW_MILLIS, LOCK_MILLIS) * 2;
        attempts.entrySet().removeIf(entry -> {
            AttemptRecord r = entry.getValue();
            long lastActivity = Math.max(r.windowStart, r.lockedUntil);
            return now - lastActivity > maxAge;
        });
    }

    private static class AttemptRecord {
        final int count;
        final long lockedUntil; // 0 = kilitli değil
        final long windowStart;

        AttemptRecord(int count, long lockedUntil, long windowStart) {
            this.count = count;
            this.lockedUntil = lockedUntil;
            this.windowStart = windowStart;
        }
    }
}
