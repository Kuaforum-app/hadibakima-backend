package com.bunyaminbanazili.berberrandevusistemi.response;

import com.bunyaminbanazili.berberrandevusistemi.enums.AnnouncementAudience;
import com.bunyaminbanazili.berberrandevusistemi.enums.AnnouncementKind;

import java.time.LocalDateTime;

public record AnnouncementResponse(
        Long id,
        String title,
        String message,
        AnnouncementKind kind,
        AnnouncementAudience audience,
        boolean showOnShowcase,
        boolean active,
        LocalDateTime expiresAt,
        String createdByName,
        LocalDateTime createdAt,
        long totalRecipients,
        long sentCount,
        long skippedCount,
        long pendingCount
) {
}
