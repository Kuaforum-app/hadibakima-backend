package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.SaloonService;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentSource;
import com.bunyaminbanazili.berberrandevusistemi.mapper.DtoMapper;
import com.bunyaminbanazili.berberrandevusistemi.repository.AppointmentRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.StaffRepository;
import com.bunyaminbanazili.berberrandevusistemi.response.AppointmentResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.DashboardResponse;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.time.*;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DashboardServiceTest {

    @Mock
    private AppointmentRepository appointmentRepository;
    @Mock
    private StaffRepository staffRepository;
    @Mock
    private AvailabilityService availability;
    @Mock
    private PanelAccess panelAccess;
    @Mock
    private DtoMapper dtoMapper;
    @Mock
    private AppProperties appProperties;
    @Mock
    private Clock clock;

    private DashboardService service;

    private Business business;
    private Staff staff;
    private CustomUserDetails staffUser;
    private CustomUserDetails ownerUser;

    private static final LocalDate TEST_DATE = LocalDate.of(2025, 1, 15); // Çarşamba
    private static final LocalDateTime NOW = LocalDateTime.of(2025, 1, 15, 10, 0);
    private static final LocalDateTime DAY_START = TEST_DATE.atStartOfDay();
    private static final LocalDateTime DAY_END = TEST_DATE.plusDays(1).atStartOfDay();
    private static final LocalDateTime WEEK_START = TEST_DATE.with(DayOfWeek.MONDAY).atStartOfDay();

    @BeforeEach
    void setUp() {
        when(clock.instant()).thenReturn(NOW.atZone(ZoneId.systemDefault()).toInstant());
        when(clock.getZone()).thenReturn(ZoneId.systemDefault());
        when(appProperties.bookingWindowDays()).thenReturn(30);

        service = new DashboardService(appointmentRepository, staffRepository, availability, panelAccess, dtoMapper, appProperties, clock);

        business = new Business();
        business.setId(1L);
        business.setWorkStartTime(LocalTime.of(9, 0));
        business.setWorkEndTime(LocalTime.of(19, 0));
        business.setClosedDays(Set.of(7));

        staff = new Staff();
        staff.setId(10L);
        staff.setBusiness(business);
        staff.setFullName("Test Berber");
        staff.setAvatarUrl("avatar.png");
        staff.setWorkStartTime(LocalTime.of(9, 0));
        staff.setWorkEndTime(LocalTime.of(18, 0));
        staff.setOffDays(Set.of());
        staff.setActive(true);
        staff.setSortOrder(0);

        staffUser = new CustomUserDetails(10L, 1L, "staff@test.com", "pass", CustomUserDetails.STAFF, true);
        ownerUser = new CustomUserDetails(10L, 1L, "owner@test.com", "pass", CustomUserDetails.OWNER, true);

        when(panelAccess.currentStaff(staffUser)).thenReturn(staff);
        when(panelAccess.currentStaff(ownerUser)).thenReturn(staff);
        when(staffRepository.findByBusinessIdAndActiveTrueOrderBySortOrderAscIdAsc(1L)).thenReturn(List.of(staff));

        // AvailabilityService mock'ları
        AvailabilityService.Window window = new AvailabilityService.Window(DAY_START.plusHours(9), DAY_START.plusHours(18));
        when(availability.workingWindow(staff, TEST_DATE)).thenReturn(Optional.of(window));
        when(availability.bookedMinutes(staff, window)).thenReturn(60L); // 1 saat dolu
        when(availability.freeSlots(staff, TEST_DATE, 30, null)).thenReturn(List.of(LocalTime.of(10, 0), LocalTime.of(10, 30)));

        // DtoMapper mock
        when(dtoMapper.toAppointment(any(Appointment.class))).thenAnswer(inv -> {
            Appointment a = inv.getArgument(0);
            return new AppointmentResponse(a.getId(), a.getStaff().getId(), a.getStaff().getFullName(),
                    a.getCustomerName(), a.getCustomerPhone(), List.of(), a.getStartTime(), a.getEndTime(),
                    a.getDurationMinutes(), null, a.getTotalPrice(), a.getStatus(), a.getSource(),
                    a.getNote(), null, null, a.isStaffAssigned(), null, null, null, null, null, null, null, null);
        });
    }

    private Appointment createAppointment(Long id, LocalDateTime start, LocalDateTime end, AppointmentStatus status, BigDecimal price) {
        Appointment a = new Appointment();
        a.setId(id);
        a.setBusiness(business);
        a.setStaff(staff);
        a.setCustomerName("Müşteri " + id);
        a.setCustomerPhone("5551234567");
        a.setStartTime(start);
        a.setEndTime(end);
        a.setDurationMinutes((int) Duration.between(start, end).toMinutes());
        a.setTotalPrice(price);
        a.setStatus(status);
        a.setSource(AppointmentSource.ONLINE);
        a.setNote("");
        a.setManageToken("token-" + id);
        a.setStaffAssigned(true);
        return a;
    }

    @Test
    void forStaff_todayCount_sadeceBlockingSayilir_rejectedVePendingSayilmaz() throws Exception {
        // 1 CONFIRMED (blocking), 1 REJECTED, 1 PENDING, 1 CANCELED
        Appointment confirmed = createAppointment(1L, NOW.plusHours(1), NOW.plusHours(2), AppointmentStatus.CONFIRMED, new BigDecimal("100.00"));
        Appointment rejected = createAppointment(2L, NOW.plusHours(2), NOW.plusHours(3), AppointmentStatus.REJECTED, new BigDecimal("150.00"));
        Appointment pending = createAppointment(3L, NOW.plusHours(3), NOW.plusHours(4), AppointmentStatus.PENDING, new BigDecimal("200.00"));
        Appointment canceled = createAppointment(4L, NOW.minusHours(1), NOW, AppointmentStatus.CANCELED, new BigDecimal("50.00"));

        when(appointmentRepository.findForPanel(eq(1L), eq(10L), eq(DAY_START), eq(DAY_END)))
                .thenReturn(List.of(confirmed, rejected, pending, canceled));
        when(appointmentRepository.findForPanel(eq(1L), eq(10L), eq(NOW), any()))
                .thenReturn(Collections.emptyList()); // upcoming boş
        when(appointmentRepository.findForPanel(eq(1L), eq(10L), eq(WEEK_START), eq(DAY_END)))
                .thenReturn(List.of(confirmed)); // hafta için sadece confirmed

        DashboardResponse response = service.forStaff(staffUser, TEST_DATE);

        // todayCount = 1 (sadece CONFIRMED)
        assertThat(response.todayCount()).isEqualTo(1);
        // completedToday = 0
        assertThat(response.completedToday()).isEqualTo(0);
        // remainingToday = 1 (CONFIRMED ve startTime > now)
        assertThat(response.remainingToday()).isEqualTo(1);
        // expectedTodayRevenue = CONFIRMED fiyatı (100), PENDING (200) dahil DEĞİL
        assertThat(response.expectedTodayRevenue()).isEqualByComparingTo("100.00");
        // todayRevenue = 0 (hiçbiri COMPLETED değil)
        assertThat(response.todayRevenue()).isEqualByComparingTo("0.00");
        // pendingCount = 0 (upcoming boş)
        assertThat(response.pendingCount()).isEqualTo(0);
        // todayAppointments listesi 4 elemanlı (hepsi dahil, CANCELED da dahil)
        assertThat(response.todayAppointments()).hasSize(4);
    }

    @Test
    void forStaff_expectedTodayRevenue_pendingFiyatiniIcermiyor() throws Exception {
        Appointment confirmed = createAppointment(1L, NOW.plusHours(1), NOW.plusHours(2), AppointmentStatus.CONFIRMED, new BigDecimal("100.00"));
        Appointment pending = createAppointment(2L, NOW.plusHours(2), NOW.plusHours(3), AppointmentStatus.PENDING, new BigDecimal("200.00"));
        Appointment completed = createAppointment(3L, NOW.minusHours(2), NOW.minusHours(1), AppointmentStatus.COMPLETED, new BigDecimal("300.00"));

        when(appointmentRepository.findForPanel(eq(1L), eq(10L), eq(DAY_START), eq(DAY_END)))
                .thenReturn(List.of(confirmed, pending, completed));
        when(appointmentRepository.findForPanel(eq(1L), eq(10L), eq(NOW), any()))
                .thenReturn(Collections.emptyList());
        when(appointmentRepository.findForPanel(eq(1L), eq(10L), eq(WEEK_START), eq(DAY_END)))
                .thenReturn(List.of(completed, confirmed));

        DashboardResponse response = service.forStaff(staffUser, TEST_DATE);

        // expectedTodayRevenue = COMPLETED (300) + CONFIRMED (100) = 400
        // PENDING (200) dahil DEĞİL
        assertThat(response.expectedTodayRevenue()).isEqualByComparingTo("400.00");
        // todayRevenue = sadece COMPLETED = 300
        assertThat(response.todayRevenue()).isEqualByComparingTo("300.00");
    }

    @Test
    void forStaff_remainingToday_pendingSayilmaz_sadeceConfirmedVeGelecek() throws Exception {
        // CONFIRMED ama geçmişte (başlamış) -> remaining sayılmamalı
        Appointment confirmedPast = createAppointment(1L, NOW.minusHours(2), NOW.minusHours(1), AppointmentStatus.CONFIRMED, new BigDecimal("100.00"));
        // CONFIRMED ve gelecekte -> remaining sayılmalı
        Appointment confirmedFuture = createAppointment(2L, NOW.plusHours(1), NOW.plusHours(2), AppointmentStatus.CONFIRMED, new BigDecimal("150.00"));
        // PENDING ve gelecekte -> remaining sayılmamalı
        Appointment pendingFuture = createAppointment(3L, NOW.plusHours(2), NOW.plusHours(3), AppointmentStatus.PENDING, new BigDecimal("200.00"));
        // NO_SHOW -> remaining sayılmamalı (blocking ama confirmed değil)
        Appointment noShow = createAppointment(4L, NOW.plusHours(3), NOW.plusHours(4), AppointmentStatus.NO_SHOW, new BigDecimal("250.00"));

        when(appointmentRepository.findForPanel(eq(1L), eq(10L), eq(DAY_START), eq(DAY_END)))
                .thenReturn(List.of(confirmedPast, confirmedFuture, pendingFuture, noShow));
        when(appointmentRepository.findForPanel(eq(1L), eq(10L), eq(NOW), any()))
                .thenReturn(Collections.emptyList());
        when(appointmentRepository.findForPanel(eq(1L), eq(10L), eq(WEEK_START), eq(DAY_END)))
                .thenReturn(Collections.emptyList());

        DashboardResponse response = service.forStaff(staffUser, TEST_DATE);

        // remainingToday = 1 (sadece confirmedFuture)
        assertThat(response.remainingToday()).isEqualTo(1);
        // todayCount = 3 (confirmedPast, confirmedFuture, noShow - PENDING hariç)
        assertThat(response.todayCount()).isEqualTo(3);
    }

    @Test
    void forBusiness_staffSummary_todayCount_rejectedSayilmaz() throws Exception {
        // Aynı berber için: 1 CONFIRMED, 1 REJECTED, 1 PENDING
        Appointment confirmed = createAppointment(1L, NOW.plusHours(1), NOW.plusHours(2), AppointmentStatus.CONFIRMED, new BigDecimal("100.00"));
        Appointment rejected = createAppointment(2L, NOW.plusHours(2), NOW.plusHours(3), AppointmentStatus.REJECTED, new BigDecimal("150.00"));
        Appointment pending = createAppointment(3L, NOW.plusHours(3), NOW.plusHours(4), AppointmentStatus.PENDING, new BigDecimal("200.00"));

        when(appointmentRepository.findForPanel(eq(1L), eq(null), eq(DAY_START), eq(DAY_END)))
                .thenReturn(List.of(confirmed, rejected, pending));
        when(appointmentRepository.findForPanel(eq(1L), eq(null), eq(NOW), any()))
                .thenReturn(Collections.emptyList());
        when(appointmentRepository.findForPanel(eq(1L), eq(null), eq(WEEK_START), eq(DAY_END)))
                .thenReturn(List.of(confirmed));

        DashboardResponse response = service.forBusiness(ownerUser, TEST_DATE);

        assertThat(response.staffSummaries()).hasSize(1);
        DashboardResponse.StaffDaySummary summary = response.staffSummaries().get(0);
        // staff summary todayCount = 1 (sadece CONFIRMED)
        assertThat(summary.todayCount()).isEqualTo(1);
        // completedToday = 0
        assertThat(summary.completedToday()).isEqualTo(0);
        // todayRevenue = 0
        assertThat(summary.todayRevenue()).isEqualByComparingTo("0.00");
    }

    @Test
    void forStaff_noShow_blockingKumesindeSayilir_amaRemainingVeExpectedHariç() throws Exception {
        Appointment noShow = createAppointment(1L, NOW.plusHours(1), NOW.plusHours(2), AppointmentStatus.NO_SHOW, new BigDecimal("100.00"));
        Appointment confirmed = createAppointment(2L, NOW.plusHours(2), NOW.plusHours(3), AppointmentStatus.CONFIRMED, new BigDecimal("150.00"));

        when(appointmentRepository.findForPanel(eq(1L), eq(10L), eq(DAY_START), eq(DAY_END)))
                .thenReturn(List.of(noShow, confirmed));
        when(appointmentRepository.findForPanel(eq(1L), eq(10L), eq(NOW), any()))
                .thenReturn(Collections.emptyList());
        when(appointmentRepository.findForPanel(eq(1L), eq(10L), eq(WEEK_START), eq(DAY_END)))
                .thenReturn(List.of(confirmed));

        DashboardResponse response = service.forStaff(staffUser, TEST_DATE);

        // todayCount = 2 (NO_SHOW + CONFIRMED)
        assertThat(response.todayCount()).isEqualTo(2);
        // remainingToday = 1 (sadece CONFIRMED)
        assertThat(response.remainingToday()).isEqualTo(1);
        // expectedTodayRevenue = CONFIRMED (150) - NO_SHOW dahil DEĞİL
        assertThat(response.expectedTodayRevenue()).isEqualByComparingTo("150.00");
        // todayRevenue = 0 (hiçbiri COMPLETED değil)
        assertThat(response.todayRevenue()).isEqualByComparingTo("0.00");
    }
}
