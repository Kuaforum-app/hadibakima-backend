package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.exception.TooManyRequestsException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class BookingFloodGuard {

    private final int maxPerHour;
    private final Clock clock;
    private final Map<Long, ArrayDeque<Long>> hits = new ConcurrentHashMap<>();
    private long checkCounter = 0;

    public BookingFloodGuard(
            @Value("${app.max-requests-per-business-hour:30}") int maxPerHour,
            Clock clock) {
        this.maxPerHour = maxPerHour;
        this.clock = clock;
    }

    public void check(Long businessId) {
        long now = clock.instant().toEpochMilli();
        long oneHourAgo = now - 3_600_000L;

        ArrayDeque<Long> deque = hits.computeIfAbsent(businessId, k -> new ArrayDeque<>());

        synchronized (deque) {
            while (!deque.isEmpty() && deque.peekFirst() < oneHourAgo) {
                deque.pollFirst();
            }

            if (deque.size() >= maxPerHour) {
                throw new TooManyRequestsException(
                        "Bu işletme şu anda çok fazla randevu isteği alıyor. Lütfen biraz sonra tekrar deneyin veya işletmeyi arayın.");
            }

            deque.addLast(now);
        }

        checkCounter++;
        if (checkCounter % 1000 == 0) {
            cleanupEmptyQueues();
        }
    }

    private void cleanupEmptyQueues() {
        hits.entrySet().removeIf(entry -> entry.getValue().isEmpty());
    }
}
