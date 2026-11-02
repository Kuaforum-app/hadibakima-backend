package com.bunyaminbanazili.berberrandevusistemi.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import java.time.LocalDate;

/**
 * Abonelik yönetimi. Hepsi isteğe bağlı:
 * extendYears: mevcut bitişten (geçmişse bugünden) itibaren uzatır; endsAt: tarihi direkt ayarlar;
 * active: işletmeyi durdurur / açar; trial: deneme işaretini elle ayarlar (extendYears verilince otomatik false olur).
 */
public record UpdateSubscriptionRequest(
        @Min(1) @Max(10) Integer extendYears,
        LocalDate endsAt,
        Boolean active,
        Boolean trial,
        Boolean published,
        /** Müşterilere SMS gönderimini aç/kapat */
        Boolean smsEnabled
) {
}
