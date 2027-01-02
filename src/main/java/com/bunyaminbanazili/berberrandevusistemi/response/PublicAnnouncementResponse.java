package com.bunyaminbanazili.berberrandevusistemi.response;

import com.bunyaminbanazili.berberrandevusistemi.enums.AnnouncementKind;

import java.time.LocalDateTime;

/** Müşteri vitrini (/b/{slug}) ve takip sayfasında (/r/{token}) görünen aktif duyuru. */
public record PublicAnnouncementResponse(
        Long id,
        String title,
        String message,
        AnnouncementKind kind,
        LocalDateTime expiresAt,
        LocalDateTime createdAt
) {
}
