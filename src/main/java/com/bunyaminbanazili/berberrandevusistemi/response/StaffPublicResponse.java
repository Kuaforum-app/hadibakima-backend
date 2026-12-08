package com.bunyaminbanazili.berberrandevusistemi.response;

import java.util.List;

/** Müşteriye gösterilen berber kartı (e-posta / telefon yok). */
public record StaffPublicResponse(
        Long id,
        String fullName,
        String title,
        String bio,
        String avatarUrl,
        Integer experienceYears,
        List<String> certificates,
        List<String> portfolioImages,
        List<MediaItemResponse> portfolioItems,
        List<Long> serviceIds
) {
}
