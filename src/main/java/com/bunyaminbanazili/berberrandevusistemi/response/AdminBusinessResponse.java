package com.bunyaminbanazili.berberrandevusistemi.response;

import com.bunyaminbanazili.berberrandevusistemi.enums.SubscriptionPlan;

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
        SubscriptionPlan plan,
        LocalDateTime createdAt,
        boolean published,
        /** Sahibin telefonu (satış/destek için arama) */
        String ownerPhone,
        /** Son 30 günde gelen istek + elle eklenen randevu sayısı (işletme sistemi kullanıyor mu) */
        long appointmentsLast30Days,
        /** Yöneticinin tekrar ara tarihi */
        LocalDate followUpOn,
        /** İşletmeden birinin son giriş / uygulama açışı */
        LocalDateTime lastSeenAt,
        /** Kart aboneliği; hiç kart bağlanmamışsa null */
        AdminCardResponse card
) {
}
