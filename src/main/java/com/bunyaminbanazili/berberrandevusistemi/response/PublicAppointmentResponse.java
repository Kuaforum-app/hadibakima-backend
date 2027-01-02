package com.bunyaminbanazili.berberrandevusistemi.response;

import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Müşterinin gördüğü randevu özeti. status=PENDING iken "İsteğiniz iletildi, berber onaylayınca saat kesinleşecek",
 * CONFIRMED iken kesin saat (startTime-endTime), REJECTED iken "Uygun değil" + rejectReason gösterilir. manageToken ile /api/public/appointments/{token}
 * adresinden tekrar açılabilir; PWA bunu localStorage'da tutup "Randevularım" gösterebilir.
 */
public record PublicAppointmentResponse(
        String manageToken,
        String businessName,
        String businessSlug,
        String businessAddress,
        String businessPhone,
        String staffName,
        List<String> serviceNames,
        LocalDateTime startTime,
        LocalDateTime endTime,
        BigDecimal totalPrice,
        AppointmentStatus status,
        /** REJECTED ise berberin açıklaması (olabilir de olmayabilir de). */
        String rejectReason,
        boolean cancellable,
        /** false: müşteri "fark etmez" dedi, berberi işletme seçecek (staffName boş). */
        boolean staffAssigned,
        /** "Başka saat seç" için: isteğin hizmetleri ve (seçildiyse) personeli (T10). */
        List<Long> serviceIds,
        Long staffId,
        /** Aynı hizmetlerle saat seçimine dönen göreli yol: {@code /b/{slug}?s=1,2&p=3} (T10). */
        String rebookPath,
        /** İşletmenin konumu (girilmediyse null): randevu sayfasındaki harita kartı ve yol tarifi için. */
        Double businessLatitude,
        Double businessLongitude,
        /** Müşteriye önerilen yeni başlangıç saati. */
        LocalDateTime proposedStartTime,
        /** Müşteriye önerilen yeni bitiş saati. */
        LocalDateTime proposedEndTime,
        /** Önerinin atandığı berberin adı. */
        String proposedStaffName,
        /** Önerinin geçerlilik süresi. */
        LocalDateTime proposalExpiresAt,
        /** Tamamlanan randevuda müşterinin bıraktığı değerlendirme (yoksa null). */
        ReviewResponse review,
        /** Aktif randevuda işletmenin vitrindeki en güncel duyurusu (varsa). */
        PublicAnnouncementResponse activeAnnouncement
) {
}
