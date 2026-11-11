package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus;
import com.bunyaminbanazili.berberrandevusistemi.enums.StaffRole;
import com.bunyaminbanazili.berberrandevusistemi.exception.ConflictException;
import com.bunyaminbanazili.berberrandevusistemi.repository.AppointmentRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.StaffRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class StaffDepartureServiceTest {

    @Mock
    private AppointmentRepository appointmentRepository;
    @Mock
    private StaffRepository staffRepository;

    private Clock clock;
    private StaffDepartureService service;

    private Business business;
    private Staff staff;
    private Staff owner;

    private static final LocalDateTime NOW = LocalDateTime.of(2025, 6, 15, 10, 0);

    @BeforeEach
    void setUp() {
        clock = Clock.fixed(Instant.parse("2025-06-15T10:00:00Z"), ZoneId.of("UTC"));

        service = new StaffDepartureService(appointmentRepository, staffRepository, clock);

        business = new Business();
        business.setId(1L);

        staff = new Staff();
        staff.setId(10L);
        staff.setBusiness(business);
        staff.setFullName("Berber Ali");
        staff.setRole(StaffRole.STAFF);
        staff.setActive(true);

        owner = new Staff();
        owner.setId(1L);
        owner.setBusiness(business);
        owner.setFullName("Sahip Ahmet");
        owner.setRole(StaffRole.OWNER);
        owner.setActive(true);
    }

    @Test
    void release_gelecekteOnayliRandevuVarsa_ConflictExceptionFirlatmali() throws Exception {
        Appointment confirmedFuture = new Appointment();
        confirmedFuture.setId(100L);
        confirmedFuture.setStaff(staff);
        confirmedFuture.setStartTime(NOW.plusDays(1));
        confirmedFuture.setEndTime(NOW.plusDays(1).plusHours(1));
        confirmedFuture.setStatus(AppointmentStatus.CONFIRMED);

        when(appointmentRepository.findOverlapping(eq(10L), any(), any(), eq(StaffDepartureService.RELEVANT)))
                .thenReturn(List.of(confirmedFuture));

        assertThatThrownBy(() -> service.release(staff))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("1 onaylı");
    }

    @Test
    void release_sadeceGecmisVeSurenRandevuVarsa_gecerVeSifirDonmeli() throws Exception {
        Appointment completedPast = new Appointment();
        completedPast.setId(1L);
        completedPast.setStaff(staff);
        completedPast.setStartTime(NOW.minusDays(2));
        completedPast.setEndTime(NOW.minusDays(2).plusHours(1));
        completedPast.setStatus(AppointmentStatus.COMPLETED);

        Appointment confirmedOngoing = new Appointment();
        confirmedOngoing.setId(2L);
        confirmedOngoing.setStaff(staff);
        confirmedOngoing.setStartTime(NOW.minusHours(1));
        confirmedOngoing.setEndTime(NOW.plusHours(1));
        confirmedOngoing.setStatus(AppointmentStatus.CONFIRMED);

        when(appointmentRepository.findOverlapping(eq(10L), any(), any(), eq(StaffDepartureService.RELEVANT)))
                .thenReturn(List.of(completedPast, confirmedOngoing));

        int result = service.release(staff);

        assertThat(result).isZero();
    }

    @Test
    void release_ikiPendingSahibeDevredilmeli_veIkiDonmeli() throws Exception {
        Appointment pending1 = new Appointment();
        pending1.setId(10L);
        pending1.setStaff(staff);
        pending1.setStartTime(NOW.plusDays(1));
        pending1.setEndTime(NOW.plusDays(1).plusHours(1));
        pending1.setStatus(AppointmentStatus.PENDING);
        pending1.setStaffAssigned(true);

        Appointment pending2 = new Appointment();
        pending2.setId(11L);
        pending2.setStaff(staff);
        pending2.setStartTime(NOW.plusDays(2));
        pending2.setEndTime(NOW.plusDays(2).plusHours(1));
        pending2.setStatus(AppointmentStatus.PENDING);
        pending2.setStaffAssigned(true);

        when(appointmentRepository.findOverlapping(eq(10L), any(), any(), eq(StaffDepartureService.RELEVANT)))
                .thenReturn(List.of(pending1, pending2));
        when(staffRepository.findByBusinessIdAndActiveTrueOrderBySortOrderAscIdAsc(1L))
                .thenReturn(List.of(owner, staff));

        int result = service.release(staff);

        assertThat(result).isEqualTo(2);
        assertThat(pending1.getStaff()).isSameAs(owner);
        assertThat(pending1.isStaffAssigned()).isFalse();
        assertThat(pending2.getStaff()).isSameAs(owner);
        assertThat(pending2.isStaffAssigned()).isFalse();
    }

    @Test
    void release_sahipYoksa_PendingeDokunulmamali() throws Exception {
        Appointment pending = new Appointment();
        pending.setId(10L);
        pending.setStaff(staff);
        pending.setStartTime(NOW.plusDays(1));
        pending.setEndTime(NOW.plusDays(1).plusHours(1));
        pending.setStatus(AppointmentStatus.PENDING);
        pending.setStaffAssigned(true);

        when(appointmentRepository.findOverlapping(eq(10L), any(), any(), eq(StaffDepartureService.RELEVANT)))
                .thenReturn(List.of(pending));
        when(staffRepository.findByBusinessIdAndActiveTrueOrderBySortOrderAscIdAsc(1L))
                .thenReturn(List.of(staff)); // Sadece kendisi var, owner yok

        int result = service.release(staff);

        assertThat(result).isZero();
        assertThat(pending.getStaff()).isSameAs(staff);
        assertThat(pending.isStaffAssigned()).isTrue();
    }

    @Test
    void release_calisanKendiSahipse_PendingeDokunulmamali() throws Exception {
        Appointment pending = new Appointment();
        pending.setId(10L);
        pending.setStaff(owner); // owner = staff
        pending.setStartTime(NOW.plusDays(1));
        pending.setEndTime(NOW.plusDays(1).plusHours(1));
        pending.setStatus(AppointmentStatus.PENDING);
        pending.setStaffAssigned(true);

        when(appointmentRepository.findOverlapping(eq(1L), any(), any(), eq(StaffDepartureService.RELEVANT)))
                .thenReturn(List.of(pending));
        when(staffRepository.findByBusinessIdAndActiveTrueOrderBySortOrderAscIdAsc(1L))
                .thenReturn(List.of(owner));

        int result = service.release(owner);

        assertThat(result).isZero();
        assertThat(pending.getStaff()).isSameAs(owner);
        assertThat(pending.isStaffAssigned()).isTrue();
    }

    @Test
    void release_hicRandevuYoksa_sifirDonmeli() throws Exception {
        when(appointmentRepository.findOverlapping(eq(10L), any(), any(), eq(StaffDepartureService.RELEVANT)))
                .thenReturn(Collections.emptyList());

        int result = service.release(staff);

        assertThat(result).isZero();
    }

    @Test
    void release_onayliRandevuSuren_devamEdiyorsa_engelSayilmaz() throws Exception {
        Appointment confirmedOngoing = new Appointment();
        confirmedOngoing.setId(1L);
        confirmedOngoing.setStaff(staff);
        confirmedOngoing.setStartTime(NOW.minusHours(1));
        confirmedOngoing.setEndTime(NOW.plusHours(1));
        confirmedOngoing.setStatus(AppointmentStatus.CONFIRMED);

        Appointment pending = new Appointment();
        pending.setId(2L);
        pending.setStaff(staff);
        pending.setStartTime(NOW.plusDays(1));
        pending.setEndTime(NOW.plusDays(1).plusHours(1));
        pending.setStatus(AppointmentStatus.PENDING);
        pending.setStaffAssigned(true);

        when(appointmentRepository.findOverlapping(eq(10L), any(), any(), eq(StaffDepartureService.RELEVANT)))
                .thenReturn(List.of(confirmedOngoing, pending));
        when(staffRepository.findByBusinessIdAndActiveTrueOrderBySortOrderAscIdAsc(1L))
                .thenReturn(List.of(owner, staff));

        int result = service.release(staff);

        assertThat(result).isEqualTo(1);
        assertThat(pending.getStaff()).isSameAs(owner);
        assertThat(pending.isStaffAssigned()).isFalse();
    }
}
