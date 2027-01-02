package com.bunyaminbanazili.berberrandevusistemi.response;

import java.util.List;

public record SessionPackageDetailResponse(
        SessionPackageResponse summary,
        List<SessionPackageUsageResponse> usages
) {
}
