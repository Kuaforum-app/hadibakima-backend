package com.bunyaminbanazili.berberrandevusistemi.response;

import com.bunyaminbanazili.berberrandevusistemi.enums.BusinessAudience;
import com.bunyaminbanazili.berberrandevusistemi.enums.BusinessCategory;
import com.bunyaminbanazili.berberrandevusistemi.enums.SubscriptionPlan;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;

/** İşletme sahibinin gördüğü işletme detayı (abonelik bilgisi dahil). */
public record BusinessResponse(
        Long id,
        String name,
        String slug,
        String publicUrl,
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
        boolean active,
        LocalDate subscriptionEndsAt,
        boolean subscriptionActive,
        /** Deneme sürümünde mi (Flutter: "Deneme süreniz X gün sonra bitiyor" uyarısı). */
        boolean trial,
        /** Paket ve sınırları; maxStaff null = sınırsız. */
        SubscriptionPlan plan,
        Integer maxStaff,
        boolean videoAllowed,
        boolean statsAllowed,
        boolean voiceAllowed,
        /** Aboneliğin bitmesine kalan gün (geçtiyse negatif). Flutter'da yenileme uyarısı için. */
        Long daysUntilExpiry,
        /** Müşteri sayfası yayında mı (sahip e-postasını doğrulayınca açılır). */
        boolean published,
        /** Müşterilere WhatsApp onay/hatırlatma mesajı gidiyor mu (işletme ayarı). */
        boolean whatsappEnabled,
        /** HadiBakıma WhatsApp hattı açık mı; kapalıyken uygulama WhatsApp ayarını göstermez. */
        boolean whatsappAvailable,
        /** Paket otomatik WhatsApp içeriyor mu (yalnız PRO); false iken uygulama ayar yerine "Pro pakette" kilidi gösterir. */
        boolean whatsappAllowed
) {
}
