package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus;
import com.bunyaminbanazili.berberrandevusistemi.exception.ConflictException;
import com.bunyaminbanazili.berberrandevusistemi.repository.AppointmentRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.StaffRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Çalışan ayrılırken (hesap silme ya da sahibin pasife alması) ileri tarihli randevuları sahipsiz kalmasın.
 * Onaylı ileri randevu varsa işlem durdurulur; bekleyen istekler işletme sahibine "berber seçilmedi" olarak devredilir.
 */
@Service
public class StaffDepartureService {

    /** Bekleyen istekler saati kapatmadığı için BLOCKING'de yok; burada ikisi birden gerekir. */
    static final Set<AppointmentStatus> RELEVANT = EnumSet.of(AppointmentStatus.CONFIRMED, AppointmentStatus.PENDING);

    private final AppointmentRepository appointmentRepository;
    private final StaffRepository staffRepository;
    private final Clock clock;

    public StaffDepartureService(AppointmentRepository appointmentRepository,
                                 StaffRepository staffRepository,
                                 Clock clock) {
        this.appointmentRepository = appointmentRepository;
        this.staffRepository = staffRepository;
        this.clock = clock;
    }

    @Transactional
    public int release(Staff staff) {
        LocalDateTime now = LocalDateTime.now(clock);
        List<Appointment> futureAppointments = appointmentRepository.findOverlapping(
                staff.getId(),
                now,
                now.plusYears(5),
                RELEVANT
        );

        long confirmedFutureCount = futureAppointments.stream()
                .filter(a -> a.getStatus() == AppointmentStatus.CONFIRMED)
                .filter(a -> a.getStartTime().isAfter(now))
                .count();

        if (confirmedFutureCount > 0) {
            throw new ConflictException(
                    "İleri tarihli " + confirmedFutureCount + " onaylı randevu var; önce başka personele taşıyın ya da iptal edin"
            );
        }

        // Bu personele yönelik bekleyen önerileri temizle; randevu işletmenin İstekler listesine düşer, işletme yeni saat verir.
        List<Appointment> proposals = appointmentRepository.findProposalsOverlapping(
                staff.getId(), now, now.plusYears(5), EnumSet.of(AppointmentStatus.PENDING));
        for (Appointment a : proposals) {
            a.clearProposal();
        }

        List<Appointment> pendingAppointments = futureAppointments.stream()
                .filter(a -> a.getStatus() == AppointmentStatus.PENDING && !a.hasProposal())
                .toList();

        if (pendingAppointments.isEmpty()) {
            return 0;
        }

        Long businessId = staff.getBusiness().getId();
        List<Staff> activeStaff = staffRepository.findByBusinessIdAndActiveTrueOrderBySortOrderAscIdAsc(businessId);
        Staff owner = activeStaff.stream()
                .filter(Staff::isOwner)
                .findFirst()
                .orElse(null);

        if (owner == null || owner.getId().equals(staff.getId())) {
            return 0;
        }

        int transferred = 0;
        for (Appointment a : pendingAppointments) {
            a.setStaff(owner);
            a.setStaffAssigned(false);
            transferred++;
        }

        return transferred;
    }
}
