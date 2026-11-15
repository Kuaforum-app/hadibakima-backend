package com.bunyaminbanazili.berberrandevusistemi.request;

import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

/**
 * Kapatılmış saati güncelleme (ör. molayı uzatma). Boş bırakılan alan değişmez.
 * reason boş metin ("") verilirse açıklama silinir. Çalışan değiştirilemez: başka çalışana
 * taşımak için silip yenisi açılır.
 */
public record TimeBlockUpdateRequest(
        LocalDateTime startTime,
        LocalDateTime endTime,
        @Size(max = 200) String reason,
        /** Yeni aralıkta randevu olsa bile güncelle (POST'taki "yine de kapat" ile aynı). */
        Boolean force
) {
    public boolean forceOrFalse() {
        return Boolean.TRUE.equals(force);
    }
}
