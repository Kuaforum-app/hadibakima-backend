package com.bunyaminbanazili.berberrandevusistemi.response;

import com.bunyaminbanazili.berberrandevusistemi.enums.CashCategory;
import com.bunyaminbanazili.berberrandevusistemi.enums.CashEntryType;
import com.bunyaminbanazili.berberrandevusistemi.enums.CashPaymentMethod;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record CashEntryResponse(
        Long id,
        CashEntryType entryType,
        CashCategory category,
        CashPaymentMethod paymentMethod,
        BigDecimal amount,
        LocalDate entryDate,
        String description,
        String staffName,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {}
