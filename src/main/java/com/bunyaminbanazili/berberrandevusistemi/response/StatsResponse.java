package com.bunyaminbanazili.berberrandevusistemi.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record StatsResponse(
        LocalDate from,
        LocalDate to,
        Totals totals,
        List<MonthStat> months,
        List<StaffStat> staff,
        List<ServiceStat> topServices,
        List<WeekdayStat> weekdays
) {
    /** dayOfWeek: 1 = Pazartesi ... 7 = Pazar (ISO). count: COMPLETED + NO_SHOW. */
    public record WeekdayStat(
            int dayOfWeek,
            long count
    ) {}

    public record Totals(
            long completedCount,
            long noShowCount,
            long canceledCount,
            long rejectedCount,
            BigDecimal revenue,
            int noShowPercent
    ) {}

    public record MonthStat(
            String month,
            long completedCount,
            long noShowCount,
            BigDecimal revenue
    ) {}

    public record StaffStat(
            Long staffId,
            String fullName,
            long completedCount,
            long noShowCount,
            BigDecimal revenue
    ) {}

    public record ServiceStat(
            Long serviceId,
            String name,
            long count
    ) {}
}
