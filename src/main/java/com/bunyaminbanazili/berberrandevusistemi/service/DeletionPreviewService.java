package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus;
import com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException;
import com.bunyaminbanazili.berberrandevusistemi.repository.AppointmentRepository;
import com.bunyaminbanazili.berberrandevusistemi.response.DeletionPreviewResponse;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.Set;

/** Hesap silme ekranı için ön bilgi (silmez). */
@Service
public class DeletionPreviewService {

    private static final Set<AppointmentStatus> UPCOMING = EnumSet.of(AppointmentStatus.PENDING, AppointmentStatus.CONFIRMED);

    private final PanelAccess access;
    private final AppointmentRepository appointments;
    private final Clock clock;

    public DeletionPreviewService(PanelAccess access, AppointmentRepository appointments, Clock clock) {
        this.access = access;
        this.appointments = appointments;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public DeletionPreviewResponse preview(CustomUserDetails user) {
        if (user.isAdmin()) throw new BadRequestException("Yönetici hesabı uygulamadan silinemez");
        Staff staff = access.currentStaff(user);
        LocalDateTime now = LocalDateTime.now(clock);
        long n = staff.isOwner()
                ? appointments.countByBusiness_IdAndStatusInAndStartTimeAfter(staff.getBusiness().getId(), UPCOMING, now)
                : appointments.countByStaff_IdAndStatusInAndStartTimeAfter(staff.getId(), UPCOMING, now);
        return new DeletionPreviewResponse(n);
    }
}
