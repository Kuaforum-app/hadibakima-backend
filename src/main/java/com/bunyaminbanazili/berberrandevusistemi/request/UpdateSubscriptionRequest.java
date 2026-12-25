package com.bunyaminbanazili.berberrandevusistemi.request;

import com.bunyaminbanazili.berberrandevusistemi.enums.SubscriptionPlan;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import java.time.LocalDate;

/**
 * Abonelik yönetimi. Hepsi isteğe bağlı:
 * extendYears: mevcut bitişten (geçmişse bugünden) itibaren uzatır; endsAt: tarihi direkt ayarlar;
 * active: işletmeyi durdurur / açar; trial: deneme işaretini elle ayarlar (extendYears verilince otomatik false olur).
 * followUpOn: tekrar ara tarihi; clearFollowUp=true tarihi siler.
 * plan: paketi değiştirir.
 * extendMonths: extendYears gibi ama ay olarak uzatır.
 */
public record UpdateSubscriptionRequest(
        @Min(1) @Max(10) Integer extendYears,
        LocalDate endsAt,
        Boolean active,
        Boolean trial,
        Boolean published,
        LocalDate followUpOn,
        Boolean clearFollowUp,
        SubscriptionPlan plan,
        @Min(1) @Max(12) Integer extendMonths
) {
}
