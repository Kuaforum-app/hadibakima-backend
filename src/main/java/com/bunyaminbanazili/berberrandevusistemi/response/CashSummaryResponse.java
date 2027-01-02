package com.bunyaminbanazili.berberrandevusistemi.response;

import com.bunyaminbanazili.berberrandevusistemi.enums.CashCategory;
import com.bunyaminbanazili.berberrandevusistemi.enums.CashPaymentMethod;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record CashSummaryResponse(
        LocalDate from,
        LocalDate to,
        BigDecimal appointmentIncome,
        long completedAppointmentCount,
        BigDecimal manualIncome,
        BigDecimal totalIncome,
        BigDecimal totalExpense,
        BigDecimal netCash,
        BigDecimal pendingPackageReceivable,
        long pendingPackageCount,
        List<MethodSummary> byPaymentMethod,
        List<CategorySummary> expenseByCategory,
        List<CashEntryResponse> entries
) {
    public record MethodSummary(
            CashPaymentMethod paymentMethod,
            BigDecimal income,
            BigDecimal expense,
            BigDecimal net
    ) {}

    public record CategorySummary(
            CashCategory category,
            BigDecimal total,
            long count
    ) {}
}
