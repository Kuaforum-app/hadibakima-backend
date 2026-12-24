package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException;
import com.bunyaminbanazili.berberrandevusistemi.exception.ForbiddenException;
import com.bunyaminbanazili.berberrandevusistemi.exception.ResourceNotFoundException;
import com.bunyaminbanazili.berberrandevusistemi.repository.StaffRepository;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;

/**
 * Kiracı izolasyonu kuralları tek yerde:
 * - Herkes sadece kendi işletmesinin verisine erişir.
 * - STAFF sadece kendi takvimine, OWNER işletmedeki tüm berberlere erişir.
 */
@Component
public class PanelAccess {

    private final StaffRepository staffRepository;
    private final Clock clock;

    public PanelAccess(StaffRepository staffRepository, Clock clock) {
        this.staffRepository = staffRepository;
        this.clock = clock;
    }

    public Staff currentStaff(CustomUserDetails user) {
        if (user == null || user.getStaffId() == null) throw new ForbiddenException("Bu işlem için yetkiniz yok");
        return staffRepository.findById(user.getStaffId())
                .orElseThrow(() -> new ResourceNotFoundException("Kullanıcı bulunamadı"));
    }

    /**
     * İşlemin yapılacağı berberi belirler. staffId boşsa giriş yapan berber.
     * Başka bir berber isteniyorsa kullanıcı işletme sahibi olmalı ve berber aynı işletmede olmalı.
     */
    public Staff targetStaff(CustomUserDetails user, Long staffId) {
        if (staffId == null || staffId.equals(user.getStaffId())) {
            return currentStaff(user);
        }
        if (!user.isOwner()) {
            throw new ForbiddenException("Sadece kendi takviminizde işlem yapabilirsiniz");
        }
        Staff target = staffRepository.findByIdAndBusinessId(staffId, user.getBusinessId())
                .orElseThrow(() -> new ResourceNotFoundException("Personel bulunamadı"));
        // Pasif (ayrılmış) çalışana randevu yazılamaz, onaylanamaz, taşınamaz (M1)
        if (!target.isActive()) throw new BadRequestException("Bu personel artık aktif değil");
        return target;
    }

    /** Listeleme filtresi: STAFF her zaman kendisi; OWNER için null = tüm berberler. */
    public Long listFilterStaffId(CustomUserDetails user, Long requestedStaffId) {
        if (user.isOwner()) {
            if (requestedStaffId != null) {
                staffRepository.findByIdAndBusinessId(requestedStaffId, user.getBusinessId())
                        .orElseThrow(() -> new ResourceNotFoundException("Personel bulunamadı"));
            }
            return requestedStaffId;
        }
        if (requestedStaffId != null && !requestedStaffId.equals(user.getStaffId())) {
            throw new ForbiddenException("Sadece kendi takviminizi görebilirsiniz");
        }
        return user.getStaffId();
    }

    /** Abonelik bittiyse yeni randevu oluşturmayı engeller (görüntüleme serbest). */
    public void requireActiveSubscription(Business business) {
        if (!business.isOpenForBooking(LocalDate.now(clock))) {
            throw new ForbiddenException("Aboneliğinizin süresi dolmuş. Yeni randevu eklemek için aboneliğinizi yenileyin.");
        }
    }
}
