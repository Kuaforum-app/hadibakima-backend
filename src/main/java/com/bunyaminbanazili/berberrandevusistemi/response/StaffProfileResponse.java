package com.bunyaminbanazili.berberrandevusistemi.response;

import com.bunyaminbanazili.berberrandevusistemi.enums.SubscriptionPlan;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;

/** Panelde berberin kendi profili (veya sahibin gördüğü çalışan detayı). */
public record StaffProfileResponse(
        Long id,
        String fullName,
        String email,
        String phoneNumber,
        String role,
        String title,
        String bio,
        String avatarUrl,
        Integer experienceYears,
        List<String> certificates,
        List<String> portfolioImages,
        List<MediaItemResponse> portfolioItems,
        /** Boşsa işletme saatleri geçerli. */
        LocalTime workStartTime,
        LocalTime workEndTime,
        Set<Integer> offDays,
        List<Long> serviceIds,
        boolean active,
        int sortOrder,
        BusinessSummary business
) {
    /** workStartTime/workEndTime: işletme saati; çalışan kendi saatini bu aralığın içinde seçer (M9). */
    public record BusinessSummary(Long id, String name, String slug, String publicUrl,
                                  LocalDate subscriptionEndsAt, boolean subscriptionActive,
                                  LocalTime workStartTime, LocalTime workEndTime,
                                  /** Paket ve sınırları; maxStaff null = sınırsız. */
                                  SubscriptionPlan plan, Integer maxStaff,
                                  boolean videoAllowed, boolean statsAllowed, boolean voiceAllowed,
                                  /** Paket otomatik WhatsApp içeriyor mu (yalnız PRO) ve HadiBakıma hattı açık mı (18 Ara). */
                                  boolean whatsappAllowed, boolean whatsappAvailable,
                                  Double latitude, Double longitude, String reminderNote) {
    }
}
