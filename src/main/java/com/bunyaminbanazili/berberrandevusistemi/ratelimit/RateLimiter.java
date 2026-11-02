package com.bunyaminbanazili.berberrandevusistemi.ratelimit;

import java.time.Clock;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Bellek içi sabit pencereli sayaç. Tek sunucu için yeterlidir; birden fazla sunucuya çıkılınca
 * Redis gibi ortak bir depoya taşınmalıdır (sadece bu sınıf değişir).
 */
public class RateLimiter {

    /** "10/5" = 5 dakikalık pencerede en fazla 10 istek. */
    public record Rule(int limit, long windowMillis) {
        public static Rule parse(String spec) {
            if (spec == null || spec.isBlank()) return null;
            String[] parts = spec.trim().split("/");
            if (parts.length != 2) throw new IllegalArgumentException("Hız sınırı biçimi 'istek/dakika' olmalı: " + spec);
            int limit = Integer.parseInt(parts[0].trim());
            long minutes = Long.parseLong(parts[1].trim());
            if (limit < 1 || minutes < 1) throw new IllegalArgumentException("Geçersiz hız sınırı: " + spec);
            return new Rule(limit, minutes * 60_000L);
        }
    }

    /** İzin verilmediyse, kaç saniye sonra tekrar denenebileceği. */
    public record Decision(boolean allowed, long retryAfterSeconds) {
    }

    private static final class Window {
        long start;
        int count;
    }

    private final Map<String, Window> windows = new ConcurrentHashMap<>();
    private final Clock clock;
    private long lastCleanup;

    public RateLimiter(Clock clock) {
        this.clock = clock;
    }

    public Decision check(String key, Rule rule) {
        long now = clock.millis();
        cleanupIfDue(now, rule.windowMillis());
        Window w = windows.computeIfAbsent(key, k -> new Window());
        synchronized (w) {
            if (now - w.start >= rule.windowMillis()) {
                w.start = now;
                w.count = 0;
            }
            if (w.count >= rule.limit()) {
                long retry = (w.start + rule.windowMillis() - now + 999) / 1000;
                return new Decision(false, Math.max(1, retry));
            }
            w.count++;
            return new Decision(true, 0);
        }
    }

    /** Eski pencereleri arada bir temizle (bellek şişmesin). */
    private void cleanupIfDue(long now, long window) {
        if (now - lastCleanup < 60_000L) return;
        lastCleanup = now;
        long maxAge = Math.max(window, 60 * 60_000L);
        for (Iterator<Map.Entry<String, Window>> it = windows.entrySet().iterator(); it.hasNext(); ) {
            Window w = it.next().getValue();
            if (now - w.start > maxAge) it.remove();
        }
    }

    int size() {
        return windows.size();
    }
}
