package com.bunyaminbanazili.berberrandevusistemi.response;

import java.util.List;

public record AnnouncementDetailResponse(
        AnnouncementResponse summary,
        String bookingUrl,
        List<AnnouncementRecipientResponse> recipients
) {
}
