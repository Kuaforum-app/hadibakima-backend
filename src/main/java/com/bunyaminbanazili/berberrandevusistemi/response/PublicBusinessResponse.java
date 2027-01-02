package com.bunyaminbanazili.berberrandevusistemi.response;

import com.bunyaminbanazili.berberrandevusistemi.enums.BusinessAudience;
import com.bunyaminbanazili.berberrandevusistemi.enums.BusinessCategory;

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
        BusinessCategory category,
        BusinessAudience audience,
        List<String> galleryImages,
        List<MediaItemResponse> galleryItems,
        List<String> videos,
        List<MediaItemResponse> videoItems,
        LocalTime workStartTime,
        LocalTime workEndTime,
        Set<Integer> closedDays,
        /** false ise "şu an online randevu alınamıyor" gösterilmeli. */
        boolean bookingOpen,
        List<ServiceResponse> services,
        List<StaffPublicResponse> staff,
        /** Müşterilere otomatik WhatsApp onay/hatırlatma gidiyor mu (hat açık ve paket PRO). Kapatma seçeneği yok (20 Ara); müşteri İSTEMİYORUM yazarak durdurur. */
        boolean whatsappMessages,
        /** Doğrulanmış müşteri değerlendirme ortalaması (henüz yoksa null). */
        Double averageRating,
        /** Doğrulanmış müşteri değerlendirme sayısı. */
        long reviewCount,
        /** İşletmenin vitrinde yayınladığı aktif duyurular (en fazla 3). */
        List<PublicAnnouncementResponse> announcements
) {
}
