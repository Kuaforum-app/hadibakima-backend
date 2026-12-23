package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.exception.ForbiddenException;
import com.bunyaminbanazili.berberrandevusistemi.repository.StaffRepository;
import org.springframework.stereotype.Service;

import java.util.Locale;

/** Abonelik paketi sınırlarını denetler (personel, video, istatistik). */
@Service
public class PlanGuard {

    private final StaffRepository staffRepository;

    public PlanGuard(StaffRepository staffRepository) {
        this.staffRepository = staffRepository;
    }

    public void requireStaffSlot(Business b) {
        Integer max = b.getPlan().getMaxStaff();
        if (max != null && staffRepository.countByBusinessIdAndActiveTrue(b.getId()) >= max) {
            throw new ForbiddenException("Paketiniz en fazla " + max + " personele izin veriyor.");
        }
    }

    public void requireVideo(Business b) {
        if (!b.getPlan().isVideoAllowed()) {
            throw new ForbiddenException("Video yükleme paketinizde yok.");
        }
    }

    public void requireStats(Business b) {
        if (!b.getPlan().isStatsAllowed()) {
            throw new ForbiddenException("İstatistikler Pro pakette.");
        }
    }

    public static boolean isVideoUrl(String url) {
        if (url == null) return false;
        String lower = url.toLowerCase(Locale.ROOT);
        return lower.endsWith(".mp4") || lower.endsWith(".mov") || lower.endsWith(".webm") || lower.endsWith(".m4v");
    }
}
