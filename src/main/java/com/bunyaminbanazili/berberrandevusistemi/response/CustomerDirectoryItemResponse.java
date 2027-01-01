package com.bunyaminbanazili.berberrandevusistemi.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record CustomerDirectoryItemResponse(
        String phone,
        String name,
        String note,
        int completedCount,
        int noShowCount,
        int canceledCount,
        int totalAppointments,
        BigDecimal totalSpent,
        LocalDateTime firstVisitAt,
        LocalDateTime lastVisitAt,
        Integer avgIntervalDays,
        LocalDate expectedNextVisitDate,
        Integer overdueDays,
        Integer score,
        String segment,
        Long nextAppointmentId,
        LocalDateTime nextAppointmentStart,
        LocalDateTime nextAppointmentRemindedAt,
        String nextAppointmentManageUrl
) {}
