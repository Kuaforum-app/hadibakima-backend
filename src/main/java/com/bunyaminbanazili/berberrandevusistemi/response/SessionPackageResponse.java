package com.bunyaminbanazili.berberrandevusistemi.response;

import com.bunyaminbanazili.berberrandevusistemi.enums.SessionPackageStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record SessionPackageResponse(
        Long id,
        String customerName,
        String customerPhone,
        String title,
        Long serviceId,
        String serviceName,
        int totalSessions,
        int completedSessions,
        int remainingSessions,
        BigDecimal totalPrice,
        BigDecimal paidAmount,
        BigDecimal remainingAmount,
        SessionPackageStatus status,
        LocalDate expiresOn,
        String note,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
