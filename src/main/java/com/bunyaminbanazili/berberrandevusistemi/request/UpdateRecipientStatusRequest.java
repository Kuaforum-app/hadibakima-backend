package com.bunyaminbanazili.berberrandevusistemi.request;

import com.bunyaminbanazili.berberrandevusistemi.enums.AnnouncementRecipientStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateRecipientStatusRequest(
        @NotNull(message = "Alıcı durumu zorunludur")
        AnnouncementRecipientStatus status
) {
}
