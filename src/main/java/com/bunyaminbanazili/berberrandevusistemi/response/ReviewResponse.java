package com.bunyaminbanazili.berberrandevusistemi.response;

import java.time.LocalDateTime;

public record ReviewResponse(
        Long id,
        int rating,
        String comment,
        String customerDisplayName,
        String staffName,
        String serviceSummary,
        String ownerReply,
        LocalDateTime ownerRepliedAt,
        LocalDateTime createdAt
) {}
