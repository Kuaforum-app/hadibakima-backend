package com.bunyaminbanazili.berberrandevusistemi.response;

import com.bunyaminbanazili.berberrandevusistemi.entity.BusinessPayment;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record PaymentResponse(
        Long id,
        Long businessId,
        String businessName,
        BigDecimal amount,
        LocalDate paidOn,
        String method,
        String note,
        String createdBy,
        LocalDateTime createdAt
) {
    public static PaymentResponse from(BusinessPayment p) {
        return new PaymentResponse(p.getId(), p.getBusinessId(), p.getBusinessName(),
                p.getAmount(), p.getPaidOn(), p.getMethod(), p.getNote(),
                p.getCreatedBy(), p.getCreatedAt());
    }
}
