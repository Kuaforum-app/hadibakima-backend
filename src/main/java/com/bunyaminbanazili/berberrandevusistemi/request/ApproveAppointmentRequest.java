package com.bunyaminbanazili.berberrandevusistemi.request;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Berberin bekleyen isteği onaylaması.
 *
 * @param durationMinutes Randevunun süresi (en az 30 dk). Flutter'da varsayılan: suggestedDurationMinutes.
 * @param startTime       Boşsa müşterinin istediği saat; doluysa randevu bu saate alınır.
 * @param staffId         Boşsa isteğin geldiği berber; işletme sahibi başka berbere atayabilir.
 * @param totalPrice      Boşsa hizmet fiyatlarının toplamı.
 */
public record ApproveAppointmentRequest(
        @NotNull(message = "Süre boş bırakılamaz")
        @Min(value = 30, message = "Randevu süresi en az 30 dakika olmalı")
        @Max(value = 480, message = "Randevu süresi en fazla 8 saat olabilir") Integer durationMinutes,
        LocalDateTime startTime,
        Long staffId,
        @DecimalMin("0") @DecimalMax(value = "1000000", message = "Fiyat en fazla 1.000.000 olabilir") BigDecimal totalPrice
) {
}
