package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.SaloonService;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentSource;
import com.bunyaminbanazili.berberrandevusistemi.repository.AppointmentRepository;
import com.bunyaminbanazili.berberrandevusistemi.response.StatsResponse;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class StatsServiceTest {

    @Mock
    private AppointmentRepository appointmentRepository;
    @Mock
    private PanelAccess panelAccess;
    @Mock
    private Clock clock;
    @Mock
    private com.bunyaminbanazili.berberrandevusistemi.repository.BusinessRepository businessRepository;

    private StatsService service;

    private Business business;
    private Staff staff1;
    private Staff staff2;
    private SaloonService service1;
    private SaloonService service2;
    private CustomUserDetails ownerUser;
    private CustomUserDetails staffUser;

    private static final LocalDate TODAY = LocalDate.of(2025, 6, 15);
    private static final LocalDateTime NOW = LocalDateTime.of(2025, 6, 15, 12, 0);
    private static final Instant FIXED_INSTANT = NOW.atZone(ZoneId.systemDefault()).toInstant();

    @BeforeEach
    void setUp() {
        when(clock.instant()).thenReturn(FIXED_INSTANT);
        when(clock.getZone()).thenReturn(ZoneId.systemDefault());

        business = new Business();
        business.setId(1L);
        when(businessRepository.findById(any())).thenReturn(java.util.Optional.of(business));
        service = new StatsService(appointmentRepository, panelAccess, clock, businessRepository, new PlanGuard(null));

        staff1 = new Staff();
        staff1.setId(10L);
        staff1.setBusiness(business);
        staff1.setFullName("Berber Ali");
        staff1.setActive(true);

        staff2 = new Staff();
        staff2.setId(20L);
        staff2.setBusiness(business);
        staff2.setFullName("Berber Ayşe");
        staff2.setActive(true);

        service1 = new SaloonService();
        service1.setId(100L);
        service1.setBusiness(business);
        service1.setName("Saç Kesimi");

        service2 = new SaloonService();
        service2.setId(200L);
        service2.setBusiness(business);
        service2.setName("Sakal Tıraşı");

        ownerUser = new CustomUserDetails(10L, 1L, "owner@test.com", "pass", CustomUserDetails.OWNER, true);
        staffUser = new CustomUserDetails(10L, 1L, "staff@test.com", "pass", CustomUserDetails.STAFF, true);

        when(panelAccess.listFilterStaffId(ownerUser, null)).thenReturn(null);
        when(panelAccess.listFilterStaffId(ownerUser, 20L)).thenReturn(20L);
        when(panelAccess.listFilterStaffId(staffUser, null)).thenReturn(10L);
        when(panelAccess.listFilterStaffId(staffUser, 20L)).thenThrow(new com.bunyaminbanazili.berberrandevusistemi.exception.ForbiddenException("Sadece kendi takviminizi görebilirsiniz"));
    }

    private Appointment createAppointment(Long id, LocalDateTime start, LocalDateTime end,
                                          AppointmentStatus status, BigDecimal price,
                                          Staff staff, List<SaloonService> services) {
        Appointment a = new Appointment();
        a.setId(id);
        a.setBusiness(business);
        a.setStaff(staff);
        a.setCustomerName("Müşteri " + id);
        a.setCustomerPhone("5551234567");
        a.setStartTime(start);
        a.setEndTime(end);
        a.setDurationMinutes((int) java.time.Duration.between(start, end).toMinutes());
        a.setTotalPrice(price);
        a.setStatus(status);
        a.setSource(AppointmentSource.ONLINE);
        a.setNote("");
        a.setManageToken("token-" + id);
        a.setStaffAssigned(true);
        a.setServices(services);
        return a;
    }

    @Test
    void stats_countsAndRevenue_calculatesCorrectly() {
        LocalDate from = LocalDate.of(2025, 1, 1);
        LocalDate to = LocalDate.of(2025, 6, 15);

        Appointment c1 = createAppointment(1L, LocalDateTime.of(2025, 1, 10, 10, 0), LocalDateTime.of(2025, 1, 10, 11, 0),
                AppointmentStatus.COMPLETED, new BigDecimal("100.00"), staff1, List.of(service1));
        Appointment c2 = createAppointment(2L, LocalDateTime.of(2025, 2, 10, 10, 0), LocalDateTime.of(2025, 2, 10, 11, 0),
                AppointmentStatus.COMPLETED, new BigDecimal("150.00"), staff1, List.of(service1, service2));
        Appointment ns1 = createAppointment(3L, LocalDateTime.of(2025, 3, 10, 10, 0), LocalDateTime.of(2025, 3, 10, 11, 0),
                AppointmentStatus.NO_SHOW, new BigDecimal("200.00"), staff1, List.of());
        Appointment can1 = createAppointment(4L, LocalDateTime.of(2025, 4, 10, 10, 0), LocalDateTime.of(2025, 4, 10, 11, 0),
                AppointmentStatus.CANCELED, new BigDecimal("50.00"), staff1, List.of());
        Appointment rej1 = createAppointment(5L, LocalDateTime.of(2025, 5, 10, 10, 0), LocalDateTime.of(2025, 5, 10, 11, 0),
                AppointmentStatus.REJECTED, new BigDecimal("75.00"), staff1, List.of());

        when(appointmentRepository.findForPanel(eq(1L), eq(null), any(), any()))
                .thenReturn(List.of(c1, c2, ns1, can1, rej1));

        StatsResponse response = service.stats(ownerUser, from, to, null);

        assertThat(response.totals().completedCount()).isEqualTo(2);
        assertThat(response.totals().noShowCount()).isEqualTo(1);
        assertThat(response.totals().canceledCount()).isEqualTo(1);
        assertThat(response.totals().rejectedCount()).isEqualTo(1);
        assertThat(response.totals().revenue()).isEqualByComparingTo("250.00");
        assertThat(response.totals().noShowPercent()).isEqualTo(33); // 1/(2+1)*100 = 33.33 -> 33
    }

    @Test
    void stats_weekdays_countsCompletedAndNoShowPerDay() {
        LocalDate from = LocalDate.of(2025, 6, 1);
        LocalDate to = LocalDate.of(2025, 6, 15);

        // 2025-06-02 Pazartesi, 2025-06-07 ve 06-14 Cumartesi, 2025-06-15 Pazar (NOW 12:00)
        Appointment monDone = createAppointment(1L, LocalDateTime.of(2025, 6, 2, 10, 0), LocalDateTime.of(2025, 6, 2, 11, 0),
                AppointmentStatus.COMPLETED, new BigDecimal("100.00"), staff1, List.of());
        Appointment satDone = createAppointment(2L, LocalDateTime.of(2025, 6, 7, 10, 0), LocalDateTime.of(2025, 6, 7, 11, 0),
                AppointmentStatus.COMPLETED, new BigDecimal("100.00"), staff1, List.of());
        Appointment satNoShow = createAppointment(3L, LocalDateTime.of(2025, 6, 14, 10, 0), LocalDateTime.of(2025, 6, 14, 11, 0),
                AppointmentStatus.NO_SHOW, new BigDecimal("100.00"), staff2, List.of());
        Appointment satCanceled = createAppointment(4L, LocalDateTime.of(2025, 6, 7, 12, 0), LocalDateTime.of(2025, 6, 7, 13, 0),
                AppointmentStatus.CANCELED, new BigDecimal("100.00"), staff1, List.of());
        Appointment tueRejected = createAppointment(5L, LocalDateTime.of(2025, 6, 3, 10, 0), LocalDateTime.of(2025, 6, 3, 11, 0),
                AppointmentStatus.REJECTED, new BigDecimal("100.00"), staff1, List.of());
        Appointment sunFuture = createAppointment(6L, LocalDateTime.of(2025, 6, 15, 14, 0), LocalDateTime.of(2025, 6, 15, 15, 0),
                AppointmentStatus.COMPLETED, new BigDecimal("100.00"), staff1, List.of());

        when(appointmentRepository.findForPanel(eq(1L), eq(null), any(), any()))
                .thenReturn(List.of(monDone, satDone, satNoShow, satCanceled, tueRejected, sunFuture));

        StatsResponse response = service.stats(ownerUser, from, to, null);

        assertThat(response.weekdays()).hasSize(7);
        assertThat(response.weekdays().stream().map(StatsResponse.WeekdayStat::dayOfWeek))
                .containsExactly(1, 2, 3, 4, 5, 6, 7);
        assertThat(response.weekdays().stream().map(StatsResponse.WeekdayStat::count))
                .containsExactly(1L, 0L, 0L, 0L, 0L, 2L, 0L);
    }

    @Test
    void stats_futureAppointments_notCounted() {
        LocalDate from = LocalDate.of(2025, 1, 1);
        LocalDate to = LocalDate.of(2025, 6, 15);

        Appointment pastCompleted = createAppointment(1L, LocalDateTime.of(2025, 1, 10, 10, 0), LocalDateTime.of(2025, 1, 10, 11, 0),
                AppointmentStatus.COMPLETED, new BigDecimal("100.00"), staff1, List.of());
        Appointment futureCompleted = createAppointment(2L, LocalDateTime.of(2025, 6, 20, 10, 0), LocalDateTime.of(2025, 6, 20, 11, 0),
                AppointmentStatus.COMPLETED, new BigDecimal("200.00"), staff1, List.of());
        Appointment futureConfirmed = createAppointment(3L, LocalDateTime.of(2025, 6, 20, 10, 0), LocalDateTime.of(2025, 6, 20, 11, 0),
                AppointmentStatus.CONFIRMED, new BigDecimal("300.00"), staff1, List.of());

        when(appointmentRepository.findForPanel(eq(1L), eq(null), any(), any()))
                .thenReturn(List.of(pastCompleted, futureCompleted, futureConfirmed));

        StatsResponse response = service.stats(ownerUser, from, to, null);

        assertThat(response.totals().completedCount()).isEqualTo(1);
        assertThat(response.totals().revenue()).isEqualByComparingTo("100.00");
    }

    @Test
    void stats_pendingAndConfirmed_notCountedInTotals() {
        LocalDate from = LocalDate.of(2025, 1, 1);
        LocalDate to = LocalDate.of(2025, 6, 15);

        Appointment pending = createAppointment(1L, LocalDateTime.of(2025, 1, 10, 10, 0), LocalDateTime.of(2025, 1, 10, 11, 0),
                AppointmentStatus.PENDING, new BigDecimal("100.00"), staff1, List.of());
        Appointment confirmed = createAppointment(2L, LocalDateTime.of(2025, 2, 10, 10, 0), LocalDateTime.of(2025, 2, 10, 11, 0),
                AppointmentStatus.CONFIRMED, new BigDecimal("200.00"), staff1, List.of());
        Appointment completed = createAppointment(3L, LocalDateTime.of(2025, 3, 10, 10, 0), LocalDateTime.of(2025, 3, 10, 11, 0),
                AppointmentStatus.COMPLETED, new BigDecimal("300.00"), staff1, List.of());

        when(appointmentRepository.findForPanel(eq(1L), eq(null), any(), any()))
                .thenReturn(List.of(pending, confirmed, completed));

        StatsResponse response = service.stats(ownerUser, from, to, null);

        assertThat(response.totals().completedCount()).isEqualTo(1);
        assertThat(response.totals().noShowCount()).isEqualTo(0);
        assertThat(response.totals().canceledCount()).isEqualTo(0);
        assertThat(response.totals().rejectedCount()).isEqualTo(0);
        assertThat(response.totals().revenue()).isEqualByComparingTo("300.00");
    }

    @Test
    void stats_noShowPercent_calculatesCorrectly_andZeroDenominator() {
        LocalDate from = LocalDate.of(2025, 1, 1);
        LocalDate to = LocalDate.of(2025, 6, 15);

        // 1 NO_SHOW + 3 COMPLETED = 25%
        Appointment ns1 = createAppointment(1L, LocalDateTime.of(2025, 1, 10, 10, 0), LocalDateTime.of(2025, 1, 10, 11, 0),
                AppointmentStatus.NO_SHOW, new BigDecimal("100.00"), staff1, List.of());
        Appointment c1 = createAppointment(2L, LocalDateTime.of(2025, 2, 10, 10, 0), LocalDateTime.of(2025, 2, 10, 11, 0),
                AppointmentStatus.COMPLETED, new BigDecimal("100.00"), staff1, List.of());
        Appointment c2 = createAppointment(3L, LocalDateTime.of(2025, 3, 10, 10, 0), LocalDateTime.of(2025, 3, 10, 11, 0),
                AppointmentStatus.COMPLETED, new BigDecimal("100.00"), staff1, List.of());
        Appointment c3 = createAppointment(4L, LocalDateTime.of(2025, 4, 10, 10, 0), LocalDateTime.of(2025, 4, 10, 11, 0),
                AppointmentStatus.COMPLETED, new BigDecimal("100.00"), staff1, List.of());

        when(appointmentRepository.findForPanel(eq(1L), eq(null), any(), any()))
                .thenReturn(List.of(ns1, c1, c2, c3));

        StatsResponse response = service.stats(ownerUser, from, to, null);

        assertThat(response.totals().noShowPercent()).isEqualTo(25);

        // Zero denominator
        when(appointmentRepository.findForPanel(eq(1L), eq(null), any(), any()))
                .thenReturn(Collections.emptyList());

        StatsResponse response2 = service.stats(ownerUser, from, to, null);
        assertThat(response2.totals().noShowPercent()).isEqualTo(0);
    }

    @Test
    void stats_months_emptyMonthsIncludedAndOrderedOldestToNewest() {
        LocalDate from = LocalDate.of(2025, 1, 1);
        LocalDate to = LocalDate.of(2025, 6, 15);

        // Only March has data
        Appointment c1 = createAppointment(1L, LocalDateTime.of(2025, 3, 10, 10, 0), LocalDateTime.of(2025, 3, 10, 11, 0),
                AppointmentStatus.COMPLETED, new BigDecimal("100.00"), staff1, List.of());

        when(appointmentRepository.findForPanel(eq(1L), eq(null), any(), any()))
                .thenReturn(List.of(c1));

        StatsResponse response = service.stats(ownerUser, from, to, null);

        assertThat(response.months()).hasSize(6); // Jan, Feb, Mar, Apr, May, Jun
        assertThat(response.months().get(0).month()).isEqualTo("2025-01");
        assertThat(response.months().get(0).completedCount()).isEqualTo(0);
        assertThat(response.months().get(1).month()).isEqualTo("2025-02");
        assertThat(response.months().get(2).month()).isEqualTo("2025-03");
        assertThat(response.months().get(2).completedCount()).isEqualTo(1);
        assertThat(response.months().get(2).revenue()).isEqualByComparingTo("100.00");
        assertThat(response.months().get(3).month()).isEqualTo("2025-04");
        assertThat(response.months().get(4).month()).isEqualTo("2025-05");
        assertThat(response.months().get(5).month()).isEqualTo("2025-06");
    }

    @Test
    void stats_staff_sortedByRevenueDescending_onlyWithCompletedOrNoShow() {
        LocalDate from = LocalDate.of(2025, 1, 1);
        LocalDate to = LocalDate.of(2025, 6, 15);

        // staff1: 2 COMPLETED = 300 revenue
        Appointment c1 = createAppointment(1L, LocalDateTime.of(2025, 1, 10, 10, 0), LocalDateTime.of(2025, 1, 10, 11, 0),
                AppointmentStatus.COMPLETED, new BigDecimal("100.00"), staff1, List.of());
        Appointment c2 = createAppointment(2L, LocalDateTime.of(2025, 2, 10, 10, 0), LocalDateTime.of(2025, 2, 10, 11, 0),
                AppointmentStatus.COMPLETED, new BigDecimal("200.00"), staff1, List.of());

        // staff2: 1 COMPLETED = 500 revenue (higher)
        Appointment c3 = createAppointment(3L, LocalDateTime.of(2025, 3, 10, 10, 0), LocalDateTime.of(2025, 3, 10, 11, 0),
                AppointmentStatus.COMPLETED, new BigDecimal("500.00"), staff2, List.of());

        // staff2 also has 1 NO_SHOW
        Appointment ns1 = createAppointment(4L, LocalDateTime.of(2025, 4, 10, 10, 0), LocalDateTime.of(2025, 4, 10, 11, 0),
                AppointmentStatus.NO_SHOW, new BigDecimal("0.00"), staff2, List.of());

        // staff with only CANCELED should not appear
        Appointment can1 = createAppointment(5L, LocalDateTime.of(2025, 5, 10, 10, 0), LocalDateTime.of(2025, 5, 10, 11, 0),
                AppointmentStatus.CANCELED, new BigDecimal("1000.00"), staff1, List.of());

        when(appointmentRepository.findForPanel(eq(1L), eq(null), any(), any()))
                .thenReturn(List.of(c1, c2, c3, ns1, can1));

        StatsResponse response = service.stats(ownerUser, from, to, null);

        assertThat(response.staff()).hasSize(2);
        // staff2 first (500 revenue)
        assertThat(response.staff().get(0).staffId()).isEqualTo(20L);
        assertThat(response.staff().get(0).fullName()).isEqualTo("Berber Ayşe");
        assertThat(response.staff().get(0).completedCount()).isEqualTo(1);
        assertThat(response.staff().get(0).noShowCount()).isEqualTo(1);
        assertThat(response.staff().get(0).revenue()).isEqualByComparingTo("500.00");
        // staff1 second (300 revenue)
        assertThat(response.staff().get(1).staffId()).isEqualTo(10L);
        assertThat(response.staff().get(1).completedCount()).isEqualTo(2);
        assertThat(response.staff().get(1).noShowCount()).isEqualTo(0);
        assertThat(response.staff().get(1).revenue()).isEqualByComparingTo("300.00");
    }

    @Test
    void stats_topServices_countedFromCompleted_only_max10() {
        LocalDate from = LocalDate.of(2025, 1, 1);
        LocalDate to = LocalDate.of(2025, 6, 15);

        // Create 11 services, each with one completed appointment
        List<Appointment> appointments = new java.util.ArrayList<>();
        for (int i = 1; i <= 11; i++) {
            SaloonService svc = new SaloonService();
            svc.setId((long) (1000 + i));
            svc.setBusiness(business);
            svc.setName("Hizmet " + i);
            Appointment a = createAppointment((long) i,
                    LocalDateTime.of(2025, 1, 10, 10, 0), LocalDateTime.of(2025, 1, 10, 11, 0),
                    AppointmentStatus.COMPLETED, new BigDecimal("100.00"), staff1, List.of(svc));
            appointments.add(a);
        }

        // Add some NO_SHOW and CONFIRMED with services - should not count
        SaloonService svcNoShow = new SaloonService();
        svcNoShow.setId(999L);
        svcNoShow.setBusiness(business);
        svcNoShow.setName("NoShow Hizmet");
        appointments.add(createAppointment(100L, LocalDateTime.of(2025, 2, 10, 10, 0), LocalDateTime.of(2025, 2, 10, 11, 0),
                AppointmentStatus.NO_SHOW, new BigDecimal("100.00"), staff1, List.of(svcNoShow)));

        SaloonService svcConfirmed = new SaloonService();
        svcConfirmed.setId(888L);
        svcConfirmed.setBusiness(business);
        svcConfirmed.setName("Confirmed Hizmet");
        appointments.add(createAppointment(101L, LocalDateTime.of(2025, 3, 10, 10, 0), LocalDateTime.of(2025, 3, 10, 11, 0),
                AppointmentStatus.CONFIRMED, new BigDecimal("100.00"), staff1, List.of(svcConfirmed)));

        when(appointmentRepository.findForPanel(eq(1L), eq(null), any(), any()))
                .thenReturn(appointments);

        StatsResponse response = service.stats(ownerUser, from, to, null);

        assertThat(response.topServices()).hasSize(10);
        // Hepsinin sayisi 1, bu yuzden ada gore alfabetik siralanir:
        // "Hizmet 1", "Hizmet 10", "Hizmet 11", "Hizmet 2" ... "Hizmet 8" (ilk 10)
        assertThat(response.topServices().get(0).name()).isEqualTo("Hizmet 1");
        assertThat(response.topServices().get(1).name()).isEqualTo("Hizmet 10");
        assertThat(response.topServices().get(9).name()).isEqualTo("Hizmet 8");
        // Alfabetik olarak 11. gelen "Hizmet 9" ilk 10'a girmez
        assertThat(response.topServices().stream().map(StatsResponse.ServiceStat::name)).doesNotContain("Hizmet 9");
        // NO_SHOW and CONFIRMED services not counted
        assertThat(response.topServices().stream().map(StatsResponse.ServiceStat::name)).doesNotContain("NoShow Hizmet");
        assertThat(response.topServices().stream().map(StatsResponse.ServiceStat::name)).doesNotContain("Confirmed Hizmet");
    }

    @Test
    void stats_fromAfterTo_throwsBadRequestException() {
        LocalDate from = LocalDate.of(2025, 6, 20);
        LocalDate to = LocalDate.of(2025, 6, 15);

        assertThatThrownBy(() -> service.stats(ownerUser, from, to, null))
                .isInstanceOf(com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException.class);
    }

    @Test
    void stats_rangeLongerThan366Days_throwsBadRequestException() {
        LocalDate from = LocalDate.of(2024, 1, 1);
        LocalDate to = LocalDate.of(2025, 6, 15); // > 366 days

        assertThatThrownBy(() -> service.stats(ownerUser, from, to, null))
                .isInstanceOf(com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException.class);
    }

    @Test
    void stats_toInFuture_clampedToToday_findForPanelReceivesClampedTo() {
        LocalDate from = LocalDate.of(2025, 1, 1);
        LocalDate to = LocalDate.of(2025, 12, 31); // Future

        when(appointmentRepository.findForPanel(eq(1L), eq(null), any(), any()))
                .thenReturn(Collections.emptyList());

        service.stats(ownerUser, from, to, null);

        ArgumentCaptor<LocalDateTime> toCaptor = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(appointmentRepository).findForPanel(eq(1L), eq(null), any(), toCaptor.capture());

        LocalDateTime capturedTo = toCaptor.getValue();
        // to should be clamped to today (2025-06-15) + 1 day at start of day
        assertThat(capturedTo).isEqualTo(LocalDate.of(2025, 6, 16).atStartOfDay());
    }

    @Test
    void stats_findForPanelReceivesFilterFromAccess() {
        LocalDate from = LocalDate.of(2025, 1, 1);
        LocalDate to = LocalDate.of(2025, 6, 15);

        when(appointmentRepository.findForPanel(eq(1L), eq(20L), any(), any()))
                .thenReturn(Collections.emptyList());

        service.stats(ownerUser, from, to, 20L);

        verify(appointmentRepository).findForPanel(eq(1L), eq(20L), any(), any());
    }

    @Test
    void stats_staffUser_onlySeesOwnData() {
        LocalDate from = LocalDate.of(2025, 1, 1);
        LocalDate to = LocalDate.of(2025, 6, 15);

        Appointment c1 = createAppointment(1L, LocalDateTime.of(2025, 1, 10, 10, 0), LocalDateTime.of(2025, 1, 10, 11, 0),
                AppointmentStatus.COMPLETED, new BigDecimal("100.00"), staff1, List.of());

        when(appointmentRepository.findForPanel(eq(1L), eq(10L), any(), any()))
                .thenReturn(List.of(c1));

        StatsResponse response = service.stats(staffUser, from, to, null);

        assertThat(response.totals().completedCount()).isEqualTo(1);
        verify(appointmentRepository).findForPanel(eq(1L), eq(10L), any(), any());
    }

    @Test
    void stats_nullTotalPrice_treatedAsZero() {
        LocalDate from = LocalDate.of(2025, 1, 1);
        LocalDate to = LocalDate.of(2025, 6, 15);

        Appointment c1 = createAppointment(1L, LocalDateTime.of(2025, 1, 10, 10, 0), LocalDateTime.of(2025, 1, 10, 11, 0),
                AppointmentStatus.COMPLETED, null, staff1, List.of());

        when(appointmentRepository.findForPanel(eq(1L), eq(null), any(), any()))
                .thenReturn(List.of(c1));

        StatsResponse response = service.stats(ownerUser, from, to, null);

        assertThat(response.totals().completedCount()).isEqualTo(1);
        assertThat(response.totals().revenue()).isEqualByComparingTo("0.00");
    }

    @Test
    void stats_defaultFromAndTo_whenNullsProvided() {
        // to=null -> today, from=null -> 5 months before today's month start
        when(appointmentRepository.findForPanel(eq(1L), eq(null), any(), any()))
                .thenReturn(Collections.emptyList());

        service.stats(ownerUser, null, null, null);

        ArgumentCaptor<LocalDateTime> fromCaptor = ArgumentCaptor.forClass(LocalDateTime.class);
        ArgumentCaptor<LocalDateTime> toCaptor = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(appointmentRepository).findForPanel(eq(1L), eq(null), fromCaptor.capture(), toCaptor.capture());

        // to should be today + 1 day at start
        assertThat(toCaptor.getValue()).isEqualTo(TODAY.plusDays(1).atStartOfDay());
        // from should be 5 months before today's month, day 1
        LocalDate expectedFrom = TODAY.minusMonths(5).withDayOfMonth(1);
        assertThat(fromCaptor.getValue()).isEqualTo(expectedFrom.atStartOfDay());
    }
}
