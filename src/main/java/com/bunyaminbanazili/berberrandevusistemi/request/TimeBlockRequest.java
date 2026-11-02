package com.bunyaminbanazili.berberrandevusistemi.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

/** Saat kapatma (mola, izin...). staffId boşsa giriş yapan berber. */
public record TimeBlockRequest(
        Long staffId,
        @NotNull(message = "Başlangıç boş olamaz") LocalDateTime startTime,
        @NotNull(message = "Bitiş boş olamaz") LocalDateTime endTime,
        @Size(max = 200) String reason
) {
}
