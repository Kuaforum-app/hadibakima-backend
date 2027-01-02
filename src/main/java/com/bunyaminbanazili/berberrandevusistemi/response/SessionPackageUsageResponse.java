package com.bunyaminbanazili.berberrandevusistemi.response;

import java.time.LocalDateTime;

public record SessionPackageUsageResponse(
        Long id,
        int sessionNumber,
        LocalDateTime usedAt,
        Long staffId,
        String staffName,
        Long appointmentId,
        String note
) {
}
