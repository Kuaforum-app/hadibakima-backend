package com.bunyaminbanazili.berberrandevusistemi.response;

import java.time.LocalTime;
import java.util.List;
import java.util.Set;

/** QR'dan açılan sayfanın tüm verisi: işletme vitrini + hizmetler + berberler. */
public record PublicBusinessResponse(
        String name,
        String slug,
        String phoneNumber,
        String address,
        String bio,
        String avatarUrl,
        String coverImageUrl,
        String coverColor,
        String instagramUrl,
        Double latitude,
        Double longitude,
        List<String> galleryImages,
        List<String> videos,
        LocalTime workStartTime,
        LocalTime workEndTime,
        Set<Integer> closedDays,
        /** false ise "şu an online randevu alınamıyor" gösterilmeli. */
        boolean bookingOpen,
        List<ServiceResponse> services,
        List<StaffPublicResponse> staff
) {
}
