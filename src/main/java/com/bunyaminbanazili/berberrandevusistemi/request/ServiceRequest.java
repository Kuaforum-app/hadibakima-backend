package com.bunyaminbanazili.berberrandevusistemi.request;

import jakarta.validation.constraints.*;
import jakarta.validation.constraints.DecimalMax;

import java.math.BigDecimal;
import java.util.List;

public record ServiceRequest(
        @NotBlank(message = "Hizmet adı boş bırakılamaz") @Size(max = 120) String name,
        @Size(max = 1000) String description,
        @NotNull(message = "Fiyat boş bırakılamaz") @DecimalMin(value = "0", message = "Fiyat negatif olamaz") @DecimalMax(value = "1000000", message = "Fiyat en fazla 1.000.000 olabilir") BigDecimal price,
        /** Tahmini süre (isteğe bağlı); asıl süreyi berber randevuyu onaylarken belirler. */
        @Min(value = 5, message = "Süre en az 5 dakika olmalı")
        @Max(value = 600, message = "Süre en fazla 600 dakika olabilir") Integer durationMinutes,
        Integer sortOrder,
        Boolean active,
        /** Kombo içindeki hizmetler; null = değiştirme, boş liste = kombo değil. */
        List<Long> includesServiceIds,
        /** Hizmet fotoğrafı; null = değiştirme, boş metin = kaldır. */
        @Size(max = 255) String imageUrl
) {
}
