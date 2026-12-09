package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus;
import com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException;
import com.bunyaminbanazili.berberrandevusistemi.exception.ResourceNotFoundException;
import com.bunyaminbanazili.berberrandevusistemi.repository.AppointmentRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessRepository;
import com.bunyaminbanazili.berberrandevusistemi.response.StatsResponse;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class StatsService {

    private final AppointmentRepository appointmentRepository;
    private final PanelAccess access;
    private final Clock clock;
    private final BusinessRepository businessRepository;
    private final PlanGuard planGuard;

    public StatsService(AppointmentRepository appointmentRepository, PanelAccess access, Clock clock,
                        BusinessRepository businessRepository, PlanGuard planGuard) {
        this.appointmentRepository = appointmentRepository;
        this.access = access;
        this.clock = clock;
        this.businessRepository = businessRepository;
        this.planGuard = planGuard;
    }

    @Transactional(readOnly = true)
    public StatsResponse stats(CustomUserDetails user, LocalDate from, LocalDate to, Long staffId) {
        Business b = businessRepository.findById(user.getBusinessId())
                .orElseThrow(() -> new ResourceNotFoundException("İşletme bulunamadı"));
        planGuard.requireStats(b);

        LocalDate today = LocalDate.now(clock);
        LocalDateTime now = LocalDateTime.now(clock);

        if (to == null) {
            to = today;
        } else if (to.isAfter(today)) {
            to = today;
        }

        if (from == null) {
            from = to.minusMonths(5).withDayOfMonth(1);
        }

        if (from.isAfter(to)) {
            throw new BadRequestException("Başlangıç tarihi bitiş tarihinden sonra olamaz");
        }

        if (ChronoUnit.DAYS.between(from, to) > 366) {
            throw new BadRequestException("Tarih aralığı 366 günden uzun olamaz");
        }

        Long filter = access.listFilterStaffId(user, staffId);

        LocalDateTime fromDateTime = from.atStartOfDay();
        LocalDateTime toDateTime = to.plusDays(1).atStartOfDay();

        List<Appointment> appointments = appointmentRepository.findForPanel(
                user.getBusinessId(), filter, fromDateTime, toDateTime
        );

        List<Appointment> relevant = appointments.stream()
                .filter(a -> a.getStartTime().isBefore(now) || a.getStartTime().isEqual(now))
                .toList();

        long completedCount = 0;
        long noShowCount = 0;
        long canceledCount = 0;
        long rejectedCount = 0;
        BigDecimal revenue = BigDecimal.ZERO;

        Map<YearMonth, StatsResponse.MonthStat> monthMap = new LinkedHashMap<>();
        YearMonth startMonth = YearMonth.from(from);
        YearMonth endMonth = YearMonth.from(to);
        YearMonth current = startMonth;
        while (!current.isAfter(endMonth)) {
            monthMap.put(current, new StatsResponse.MonthStat(current.toString(), 0, 0, BigDecimal.ZERO));
            current = current.plusMonths(1);
        }

        Map<Long, StaffAccumulator> staffMap = new LinkedHashMap<>();
        Map<Long, ServiceAccumulator> serviceMap = new LinkedHashMap<>();
        long[] weekdayCounts = new long[7];

        for (Appointment a : relevant) {
            AppointmentStatus status = a.getStatus();
            YearMonth ym = YearMonth.from(a.getStartTime());
            if (status == AppointmentStatus.COMPLETED || status == AppointmentStatus.NO_SHOW) {
                weekdayCounts[a.getStartTime().getDayOfWeek().getValue() - 1]++;
            }

            switch (status) {
                case COMPLETED -> {
                    completedCount++;
                    BigDecimal price = a.getTotalPrice() != null ? a.getTotalPrice() : BigDecimal.ZERO;
                    revenue = revenue.add(price);

                    StatsResponse.MonthStat ms = monthMap.get(ym);
                    if (ms != null) {
                        monthMap.put(ym, new StatsResponse.MonthStat(
                                ms.month(), ms.completedCount() + 1, ms.noShowCount(), ms.revenue().add(price)
                        ));
                    }

                    Long sid = a.getStaff().getId();
                    StaffAccumulator sa = staffMap.get(sid);
                    if (sa == null) {
                        sa = new StaffAccumulator(sid, a.getStaff().getFullName());
                        staffMap.put(sid, sa);
                    }
                    sa.addCompleted(price);

                    for (var svc : a.getServices()) {
                        Long svcId = svc.getId();
                        ServiceAccumulator sva = serviceMap.get(svcId);
                        if (sva == null) {
                            sva = new ServiceAccumulator(svcId, svc.getName());
                            serviceMap.put(svcId, sva);
                        }
                        sva.increment();
                    }
                }
                case NO_SHOW -> {
                    noShowCount++;

                    StatsResponse.MonthStat ms = monthMap.get(ym);
                    if (ms != null) {
                        monthMap.put(ym, new StatsResponse.MonthStat(
                                ms.month(), ms.completedCount(), ms.noShowCount() + 1, ms.revenue()
                        ));
                    }

                    Long sid = a.getStaff().getId();
                    StaffAccumulator sa = staffMap.get(sid);
                    if (sa == null) {
                        sa = new StaffAccumulator(sid, a.getStaff().getFullName());
                        staffMap.put(sid, sa);
                    }
                    sa.addNoShow();
                }
                case CANCELED -> canceledCount++;
                case REJECTED -> rejectedCount++;
                default -> {}
            }
        }

        int noShowPercent = 0;
        long denominator = completedCount + noShowCount;
        if (denominator > 0) {
            noShowPercent = (int) ((noShowCount * 100 + denominator / 2) / denominator);
        }

        List<StatsResponse.MonthStat> months = new ArrayList<>(monthMap.values());

        List<StatsResponse.StaffStat> staffStats = staffMap.values().stream()
                .filter(sa -> sa.completedCount > 0 || sa.noShowCount > 0)
                .sorted(Comparator.comparing(StaffAccumulator::getRevenue).reversed())
                .map(sa -> new StatsResponse.StaffStat(sa.staffId, sa.fullName, sa.completedCount, sa.noShowCount, sa.revenue))
                .toList();

        List<StatsResponse.ServiceStat> topServices = serviceMap.values().stream()
                .sorted(Comparator.comparingLong(ServiceAccumulator::getCount).reversed()
                        .thenComparing(ServiceAccumulator::getName))
                .limit(10)
                .map(sa -> new StatsResponse.ServiceStat(sa.serviceId, sa.name, sa.count))
                .toList();

        StatsResponse.Totals totals = new StatsResponse.Totals(
                completedCount, noShowCount, canceledCount, rejectedCount, revenue, noShowPercent
        );

        List<StatsResponse.WeekdayStat> weekdays = new ArrayList<>(7);
        for (int i = 0; i < 7; i++) {
            weekdays.add(new StatsResponse.WeekdayStat(i + 1, weekdayCounts[i]));
        }

        return new StatsResponse(from, to, totals, months, staffStats, topServices, weekdays);
    }

    private static class StaffAccumulator {
        final Long staffId;
        final String fullName;
        long completedCount = 0;
        long noShowCount = 0;
        BigDecimal revenue = BigDecimal.ZERO;

        StaffAccumulator(Long staffId, String fullName) {
            this.staffId = staffId;
            this.fullName = fullName;
        }

        void addCompleted(BigDecimal price) {
            completedCount++;
            revenue = revenue.add(price);
        }

        void addNoShow() {
            noShowCount++;
        }

        BigDecimal getRevenue() {
            return revenue;
        }
    }

    private static class ServiceAccumulator {
        final Long serviceId;
        final String name;
        long count = 0;

        ServiceAccumulator(Long serviceId, String name) {
            this.serviceId = serviceId;
            this.name = name;
        }

        void increment() {
            count++;
        }

        long getCount() {
            return count;
        }

        String getName() {
            return name;
        }
    }
}
