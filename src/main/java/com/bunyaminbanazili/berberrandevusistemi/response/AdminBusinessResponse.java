package com.bunyaminbanazili.berberrandevusistemi.response;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record AdminBusinessResponse(
        Long id,
        String name,
        String slug,
        String publicUrl,
        String ownerName,
        String ownerEmail,
        long staffCount,
        boolean active,
        LocalDate subscriptionEndsAt,
        boolean subscriptionActive,
        boolean trial,
        LocalDateTime createdAt,
        boolean published,
        /** Müşterilere SMS gönderimi açık mı */
        boolean smsEnabled,
        /** Sahibin telefonu (satış/destek için arama) */
        String ownerPhone,
        /** Son 30 günde gelen istek + elle eklenen randevu sayısı (işletme sistemi kullanıyor mu) */
        long appointmentsLast30Days
) {
}
