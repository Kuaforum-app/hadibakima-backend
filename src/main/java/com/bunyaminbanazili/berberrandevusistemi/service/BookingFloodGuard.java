package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.exception.TooManyRequestsException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.ArrayDeque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

@Component
public class BookingFloodGuard {

    private final int maxPerHour;
    private final int maxPerClient;
    private final Clock clock;
    private final Map<Long, ArrayDeque<Hit>> hits = new ConcurrentHashMap<>();
    private final AtomicLong checkCounter = new AtomicLong(0);

    private record Hit(long at, String client) {
    }

    @Autowired
    public BookingFloodGuard(
            @Value("${app.max-requests-per-business-hour:30}") int maxPerHour,
            @Value("${app.max-requests-per-client-business-hour:20}") int maxPerClient,
            Clock clock) {
        this.maxPerHour = maxPerHour;
        this.maxPerClient = maxPerClient;
        this.clock = clock;
    }

    public BookingFloodGuard(int maxPerHour, Clock clock) {
        this(maxPerHour, Integer.MAX_VALUE, clock);
    }

    public void check(Long businessId) {
        check(businessId, null);
    }

    public void check(Long businessId, String clientKey) {
        long now = clock.instant().toEpochMilli();
        long oneHourAgo = now - 3_600_000L;

        ArrayDeque<Hit> deque = hits.computeIfAbsent(businessId, k -> new ArrayDeque<>());

        synchronized (deque) {
            while (!deque.isEmpty() && deque.peekFirst().at() < oneHourAgo) {
                deque.pollFirst();
            }

            if (deque.size() >= maxPerHour) {
                throw new TooManyRequestsException(
                        "Bu işletme şu anda çok fazla randevu isteği alıyor. Lütfen biraz sonra tekrar deneyin veya işletmeyi arayın.");
            }

            if (clientKey != null) {
                int clientCount = 0;
                for (Hit hit : deque) {
                    if (clientKey.equals(hit.client())) {
                        clientCount++;
                    }
                }
                if (clientCount >= maxPerClient) {
                    throw new TooManyRequestsException(
                            "Kısa sürede çok fazla randevu isteği gönderdiniz. Lütfen biraz sonra tekrar deneyin veya işletmeyi arayın.");
                }
            }

            deque.addLast(new Hit(now, clientKey));
        }

        if (checkCounter.incrementAndGet() % 1000 == 0) {
            cleanupEmptyQueues();
        }
    }

    private void cleanupEmptyQueues() {
        hits.entrySet().removeIf(entry -> entry.getValue().isEmpty());
    }
}
