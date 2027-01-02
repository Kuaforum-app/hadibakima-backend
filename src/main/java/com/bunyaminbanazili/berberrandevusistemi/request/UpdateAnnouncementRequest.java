package com.bunyaminbanazili.berberrandevusistemi.request;

import com.bunyaminbanazili.berberrandevusistemi.enums.AnnouncementKind;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

public record UpdateAnnouncementRequest(
        @Size(min = 2, max = 120, message = "Başlık 2 ile 120 karakter arasında olmalıdır")
        String title,
        @Size(min = 4, max = 600, message = "Duyuru metni 4 ile 600 karakter arasında olmalıdır")
        String message,
        AnnouncementKind kind,
        Boolean showOnShowcase,
        Boolean active,
        @Min(value = 1, message = "Geçerlilik en az 1 gün olmalıdır")
        @Max(value = 90, message = "Geçerlilik en fazla 90 gün olabilir")
        Integer expiresInDays,
        Boolean clearExpiresAt
) {
}
