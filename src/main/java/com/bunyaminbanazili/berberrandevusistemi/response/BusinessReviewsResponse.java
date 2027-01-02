package com.bunyaminbanazili.berberrandevusistemi.response;

import java.util.List;

public record BusinessReviewsResponse(
        Double averageRating,
        long reviewCount,
        /** Sırasıyla 1, 2, 3, 4 ve 5 yıldız sayıları (her zaman 5 eleman). */
        List<Long> distribution,
        List<ReviewResponse> reviews
) {}
