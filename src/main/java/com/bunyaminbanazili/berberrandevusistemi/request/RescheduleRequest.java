package com.bunyaminbanazili.berberrandevusistemi.request;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDateTime;

/** Randevuyu başka saate (ve sahip ise başka berbere) taşı. */
public record RescheduleRequest(
        @NotNull(message = "Yeni saat boş olamaz") LocalDateTime startTime,
        Long staffId
) {
}
