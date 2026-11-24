package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus;
import com.bunyaminbanazili.berberrandevusistemi.mapper.DtoMapper;
import com.bunyaminbanazili.berberrandevusistemi.repository.AppointmentRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.StaffRepository;
import com.bunyaminbanazili.berberrandevusistemi.response.AppointmentResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.DashboardResponse;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Yönetim tablosunun özet kartları ve günlük akış. */
@Service
public class DashboardService {

    private static final int FREE_SLOT_PROBE_MINUTES = 30;

    private final AppointmentRepository appointmentRepository;
    private final StaffRepository staffRepository;
    private final AvailabilityService availability;
    private final PanelAccess access;
    private final DtoMapper mapper;
    private final AppProperties props;
    private final Clock clock;

    public DashboardService(AppointmentRepository appointmentRepository, StaffRepository staffRepository,
                            AvailabilityService availability, PanelAccess access, DtoMapper mapper,
                            AppProperties props, Clock clock) {
        this.appointmentRepository = appointmentRepository;
        this.staffRepository = staffRepository;
        this.availability = availability;
        this.access = access;
        this.mapper = mapper;
        this.props = props;
        this.clock = clock;
    }

    /** Berberin kendi tablosu. */
    @Transactional(readOnly = true)
    public DashboardResponse forStaff(CustomUserDetails user, LocalDate date) {
        Staff staff = access.currentStaff(user);
        return build(user.getBusinessId(), staff.getId(), List.of(staff), date, false);
    }

    /** İşletme sahibinin tüm işletmeyi gördüğü tablo (berber bazında özetle). */
    @Transactional(readOnly = true)
    public DashboardResponse forBusiness(CustomUserDetails user, LocalDate date) {
        List<Staff> staff = staffRepository.findByBusinessIdAndActiveTrueOrderBySortOrderAscIdAsc(user.getBusinessId());
        return build(user.getBusinessId(), null, staff, date, true);
    }

    private DashboardResponse build(Long businessId, Long staffId, List<Staff> staff, LocalDate dateParam, boolean withSummaries) {
        LocalDate date = dateParam != null ? dateParam : LocalDate.now(clock);
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime dayStart = date.atStartOfDay();
        LocalDateTime dayEnd = date.plusDays(1).atStartOfDay();

        List<Appointment> today = appointmentRepository.findForPanel(businessId, staffId, dayStart, dayEnd);
        List<Appointment> todayLive = today.stream().filter(a -> a.getStatus() != AppointmentStatus.CANCELED).toList();

        // "Günün randevusu" = saati gerçekten kullananlar (onaylı, tamamlandı, gelmedi). Reddedilen /
        // süresi dolan / bekleyen istekler sayıya ve ciroya girmez (M7); zaman çizelgesinde (today) yine görünür.
        List<Appointment> todayBlocking = todayLive.stream()
                .filter(a -> AppointmentStatus.BLOCKING.contains(a.getStatus()))
                .toList();

        long completedToday = count(todayBlocking, AppointmentStatus.COMPLETED);
        long remainingToday = todayBlocking.stream()
                .filter(a -> a.getStatus() == AppointmentStatus.CONFIRMED && a.getStartTime().isAfter(now))
                .count();
        BigDecimal todayRevenue = revenue(todayBlocking, true);
        BigDecimal expectedToday = revenue(todayBlocking, false);

        // Hafta: Pazartesi -> seçilen gün; geçen hafta aynı aralık
        LocalDate weekStart = date.with(DayOfWeek.MONDAY);
        List<Appointment> week = appointmentRepository.findForPanel(businessId, staffId, weekStart.atStartOfDay(), dayEnd);
        List<Appointment> lastWeek = appointmentRepository.findForPanel(businessId, staffId,
                weekStart.minusWeeks(1).atStartOfDay(), dayEnd.minusWeeks(1));
        BigDecimal weekRevenue = revenue(week, true);
        BigDecimal lastWeekRevenue = revenue(lastWeek, true);
        Integer change = lastWeekRevenue.signum() == 0 ? null
                : weekRevenue.subtract(lastWeekRevenue).multiply(BigDecimal.valueOf(100))
                .divide(lastWeekRevenue, 0, RoundingMode.HALF_UP).intValue();

        // Sıradaki randevu ve onay bekleyenler (gelecekteki randevular)
        List<Appointment> upcoming = appointmentRepository.findForPanel(businessId, staffId, now,
                now.plusDays(props.bookingWindowDays() + 1L));
        Optional<Appointment> next = upcoming.stream()
                .filter(a -> a.getStatus().isActive())
                .min(Comparator.comparing(Appointment::getStartTime));
        long pending = count(upcoming, AppointmentStatus.PENDING);

        // Toplu sorgular: N+1 önleme
        Map<Long, List<LocalTime>> freeByStaff = availability.freeSlotsByStaff(staff, date, FREE_SLOT_PROBE_MINUTES);
        Map<Long, Long> bookedByStaff = availability.bookedMinutesByStaff(staff, date);

        long workMinutes = 0, bookedMinutes = 0;
        int freeSlots = 0;
        List<DashboardResponse.StaffDaySummary> summaries = withSummaries ? new java.util.ArrayList<>() : null;
        for (Staff s : staff) {
            Optional<AvailabilityService.Window> w = availability.workingWindow(s, date);
            long sWork = w.map(AvailabilityService.Window::minutes).orElse(0L);
            long sBooked = w.isPresent() ? bookedByStaff.getOrDefault(s.getId(), 0L) : 0L;
            workMinutes += sWork;
            bookedMinutes += sBooked;
            freeSlots += freeByStaff.getOrDefault(s.getId(), List.of()).size();
            if (withSummaries) {
                List<Appointment> mine = todayBlocking.stream().filter(a -> a.getStaff().getId().equals(s.getId())).toList();
                summaries.add(new DashboardResponse.StaffDaySummary(s.getId(), s.getFullName(), s.getAvatarUrl(),
                        mine.size(), count(mine, AppointmentStatus.COMPLETED), revenue(mine, true),
                        percent(sBooked, sWork)));
            }
        }

        List<AppointmentResponse> list = today.stream().map(mapper::toAppointment).toList();
        return new DashboardResponse(date, todayBlocking.size(), completedToday, remainingToday, pending,
                next.map(mapper::toAppointment).orElse(null),
                todayRevenue, expectedToday, weekRevenue, lastWeekRevenue, change,
                count(week, AppointmentStatus.COMPLETED),
                percent(bookedMinutes, workMinutes), freeSlots, list, summaries);
    }

    private static long count(List<Appointment> list, AppointmentStatus status) {
        return list.stream().filter(a -> a.getStatus() == status).count();
    }

    /** onlyCompleted=true: gerçekleşen ciro; false: tamamlanan + onaylı (beklenen ciro). */
    private static BigDecimal revenue(List<Appointment> list, boolean onlyCompleted) {
        return list.stream()
                .filter(a -> a.getStatus() == AppointmentStatus.COMPLETED || (!onlyCompleted && a.getStatus() == AppointmentStatus.CONFIRMED))
                .map(Appointment::getTotalPrice)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static int percent(long part, long whole) {
        if (whole <= 0) return 0;
        return (int) Math.min(100, Math.round(part * 100.0 / whole));
    }
}
