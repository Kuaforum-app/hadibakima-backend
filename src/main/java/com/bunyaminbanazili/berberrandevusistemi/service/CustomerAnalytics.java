package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.entity.SaloonService;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus;
import com.bunyaminbanazili.berberrandevusistemi.response.CustomerDirectoryItemResponse;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

public final class CustomerAnalytics {

    private CustomerAnalytics() {}

    public static CustomerDirectoryItemResponse summarize(
            String phone,
            String savedName,
            String savedNote,
            List<Appointment> appointments,
            LocalDateTime now,
            Function<Appointment, String> manageUrlFn) {

        List<Appointment> completed = appointments.stream()
                .filter(a -> a.getStatus() == AppointmentStatus.COMPLETED)
                .sorted(Comparator.comparing(Appointment::getStartTime))
                .toList();

        int completedCount = completed.size();
        int noShowCount = (int) appointments.stream().filter(a -> a.getStatus() == AppointmentStatus.NO_SHOW).count();
        int canceledCount = (int) appointments.stream().filter(a -> a.getStatus() == AppointmentStatus.CANCELED).count();
        int totalAppointments = appointments.size();

        BigDecimal totalSpent = completed.stream()
                .map(a -> a.getTotalPrice() != null ? a.getTotalPrice() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        LocalDateTime firstVisitAt = completed.isEmpty()
                ? appointments.stream().map(Appointment::getStartTime).min(Comparator.naturalOrder()).orElse(null)
                : completed.get(0).getStartTime();

        LocalDateTime lastVisitAt = completed.isEmpty() ? null : completed.get(completed.size() - 1).getStartTime();

        Appointment nextConfirmed = appointments.stream()
                .filter(a -> a.getStatus() == AppointmentStatus.CONFIRMED && a.getStartTime().isAfter(now))
                .min(Comparator.comparing(Appointment::getStartTime))
                .orElse(null);

        List<LocalDate> distinctDates = completed.stream()
                .map(a -> a.getStartTime().toLocalDate())
                .distinct()
                .sorted()
                .toList();

        Integer avgIntervalDays = null;
        if (distinctDates.size() >= 2) {
            LocalDate first = distinctDates.get(0);
            LocalDate last = distinctDates.get(distinctDates.size() - 1);
            avgIntervalDays = Math.max(1, (int) Math.round((double) ChronoUnit.DAYS.between(first, last) / (distinctDates.size() - 1)));
        }

        LocalDate expectedNextVisitDate = null;
        if (avgIntervalDays != null && lastVisitAt != null) {
            expectedNextVisitDate = lastVisitAt.toLocalDate().plusDays(avgIntervalDays);
        }

        Integer overdueDays = null;
        if (expectedNextVisitDate != null && nextConfirmed == null) {
            overdueDays = (int) ChronoUnit.DAYS.between(expectedNextVisitDate, now.toLocalDate());
        }

        int finished = completedCount + noShowCount;
        Integer score = null;
        if (finished > 0) {
            int reliability = (int) Math.round(40.0 * completedCount / finished);
            int loyalty = Math.min(25, completedCount * 5);

            int recency;
            if (lastVisitAt == null) {
                recency = 0;
            } else {
                long daysSince = Math.max(0, ChronoUnit.DAYS.between(lastVisitAt.toLocalDate(), now.toLocalDate()));
                int freshWindow = avgIntervalDays != null ? Math.max(30, avgIntervalDays) : 30;
                if (daysSince <= freshWindow) {
                    recency = 20;
                } else if (daysSince <= Math.round(freshWindow * 1.5)) {
                    recency = 12;
                } else if (daysSince <= 120) {
                    recency = 6;
                } else {
                    recency = 0;
                }
            }

            int regularity;
            if (avgIntervalDays == null) {
                regularity = completedCount >= 1 ? 8 : 0;
            } else {
                if (nextConfirmed != null || (overdueDays != null && overdueDays <= 7)) {
                    regularity = 15;
                } else if (overdueDays != null && overdueDays <= 21) {
                    regularity = 8;
                } else {
                    regularity = 3;
                }
            }

            score = Math.max(0, Math.min(100, reliability + loyalty + recency + regularity));
        }

        String segment;
        if (noShowCount >= 2 || (finished >= 2 && noShowCount * 2 >= finished)) {
            segment = "RISKLI";
        } else if (completedCount <= 1 && noShowCount == 0) {
            segment = "YENI";
        } else if (overdueDays != null && overdueDays >= 7) {
            segment = "GECIKMIS";
        } else if (score != null && score >= 80 && completedCount >= 3) {
            segment = "GUCLU";
        } else {
            segment = "DUZENLI";
        }

        String name;
        if (savedName != null && !savedName.isBlank()) {
            name = savedName.trim();
        } else {
            name = appointments.stream()
                    .max(Comparator.comparing(Appointment::getStartTime))
                    .map(Appointment::getCustomerName)
                    .orElse("Müşteri");
        }

        return new CustomerDirectoryItemResponse(
                phone,
                name,
                savedNote,
                completedCount,
                noShowCount,
                canceledCount,
                totalAppointments,
                totalSpent,
                firstVisitAt,
                lastVisitAt,
                avgIntervalDays,
                expectedNextVisitDate,
                overdueDays,
                score,
                segment,
                nextConfirmed != null ? nextConfirmed.getId() : null,
                nextConfirmed != null ? nextConfirmed.getStartTime() : null,
                nextConfirmed != null ? nextConfirmed.getCustomerRemindedAt() : null,
                nextConfirmed != null ? manageUrlFn.apply(nextConfirmed) : null
        );
    }

    public static List<String> favoriteServices(List<Appointment> appointments) {
        Map<String, Long> counts = appointments.stream()
                .filter(a -> a.getStatus() == AppointmentStatus.COMPLETED || a.getStatus() == AppointmentStatus.CONFIRMED)
                .flatMap(a -> a.getServices().stream())
                .map(SaloonService::getName)
                .filter(Objects::nonNull)
                .collect(Collectors.groupingBy(s -> s, Collectors.counting()));

        return counts.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                .limit(3)
                .map(Map.Entry::getKey)
                .toList();
    }
}
