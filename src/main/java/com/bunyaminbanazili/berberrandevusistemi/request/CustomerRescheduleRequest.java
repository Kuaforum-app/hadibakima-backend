package com.bunyaminbanazili.berberrandevusistemi.request;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDateTime;

/** Müşterinin kendi seçtiği yeni saat (işletme önerisi varsa). */
public record CustomerRescheduleRequest(
        @NotNull(message = "Yeni saat boş olamaz") LocalDateTime startTime
) {
}
