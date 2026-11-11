package com.bunyaminbanazili.berberrandevusistemi.security;

import com.bunyaminbanazili.berberrandevusistemi.exception.TooManyRequestsException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

@Component
public class LoginAttemptGuard {

    private static final int MAX_ATTEMPTS = 5;
    private static final long WINDOW_MILLIS = 15 * 60 * 1000L; // 15 dakika
    private static final long LOCK_MILLIS = 15 * 60 * 1000L;   // 15 dakika kilit
    private static final int CLEANUP_INTERVAL = 1000;

    private final Clock clock;
    private final boolean enabled;
    private final Map<String, AttemptRecord> attempts = new ConcurrentHashMap<>();
    private final AtomicInteger callCounter = new AtomicInteger(0);

    public LoginAttemptGuard(Clock clock,
                             @Value("${app.rate-limit.enabled:true}") boolean enabled) {
        this.clock = clock;
        this.enabled = enabled;
    }

    public void checkAllowed(String email) {
        if (!enabled) return;

        String key = normalizeEmail(email);
        AttemptRecord record = attempts.get(key);
        if (record == null) return;

        long now = clock.millis();
        if (record.lockedUntil > now) {
            long remainingMillis = record.lockedUntil - now;
            long minutes = (remainingMillis + 59_999L) / 60_000L; // yukarı yuvarla
            if (minutes < 1) minutes = 1;
            throw new TooManyRequestsException("Çok fazla hatalı giriş denemesi. " + minutes + " dakika sonra tekrar dene.");
        }

        // Kilit süresi dolmuşsa kaydı temizle (recordFailure tekrar sayaç başlatacak)
        if (record.lockedUntil > 0 && record.lockedUntil <= now) {
            attempts.remove(key);
        }
    }

    public void recordFailure(String email) {
        if (!enabled) return;

        String key = normalizeEmail(email);
        long now = clock.millis();

        attempts.compute(key, (k, existing) -> {
            if (existing == null) {
                return new AttemptRecord(1, 0, now);
            }

            // Pencere 15 dk'dan eskiyse sayaç sıfırla
            if (now - existing.windowStart >= WINDOW_MILLIS) {
                return new AttemptRecord(1, 0, now);
            }

            int newCount = existing.count + 1;
            long lockedUntil = existing.lockedUntil;
            if (newCount >= MAX_ATTEMPTS && lockedUntil == 0) {
                lockedUntil = now + LOCK_MILLIS;
            }
            return new AttemptRecord(newCount, lockedUntil, existing.windowStart);
        });

        maybeCleanup();
    }

    public void recordSuccess(String email) {
        if (!enabled) return;

        String key = normalizeEmail(email);
        attempts.remove(key);
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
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
