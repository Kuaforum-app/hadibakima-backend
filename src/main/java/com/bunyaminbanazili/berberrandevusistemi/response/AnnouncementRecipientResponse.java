package com.bunyaminbanazili.berberrandevusistemi.response;

import com.bunyaminbanazili.berberrandevusistemi.enums.AnnouncementRecipientStatus;

import java.time.LocalDateTime;

public record AnnouncementRecipientResponse(
        Long id,
        String customerName,
        String customerPhone,
        AnnouncementRecipientStatus status,
        LocalDateTime sentAt
) {
}
