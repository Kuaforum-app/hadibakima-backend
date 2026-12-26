package com.bunyaminbanazili.berberrandevusistemi.response;

import com.bunyaminbanazili.berberrandevusistemi.entity.AdminAuditLog;
import java.time.LocalDateTime;

public record AuditLogResponse(
        Long id,
        String actor,
        Long businessId,
        String businessName,
        String action,
        String detail,
        LocalDateTime createdAt,
        LocalDateTime resolvedAt,
        String resolvedBy
) {
    public static AuditLogResponse from(AdminAuditLog a) {
        return new AuditLogResponse(a.getId(), a.getActor(), a.getBusinessId(),
                a.getBusinessName(), a.getAction(), a.getDetail(), a.getCreatedAt(),
                a.getResolvedAt(), a.getResolvedBy());
    }
}
