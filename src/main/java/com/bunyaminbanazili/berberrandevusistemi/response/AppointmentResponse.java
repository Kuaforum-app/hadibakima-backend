package com.bunyaminbanazili.berberrandevusistemi.response;

import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentSource;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** Panelde (berber / sahip) görünen randevu. */
public record AppointmentResponse(
        Long id,
        Long staffId,
        String staffName,
        String customerName,
        String customerPhone,
        List<ServiceBrief> services,
        LocalDateTime startTime,
        LocalDateTime endTime,
        Integer durationMinutes,
        /** Onay ekranında varsayılan süre: hizmetlerin tahmini süreleri toplamı (30'un katına yuvarlanmış, en az 30). */
        Integer suggestedDurationMinutes,
        BigDecimal totalPrice,
        AppointmentStatus status,
        AppointmentSource source,
        String note,
        String rejectReason,
        LocalDateTime createdAt,
        /** false: müşteri "fark etmez" dedi, berberi sahip onaylarken seçer (staffId geçici olarak sahiptir). */
        boolean staffAssigned,
        /** İşletmenin müşteriye hatırlattığını işaretlediği an; işaretlenmediyse null. */
        LocalDateTime customerRemindedAt,
        /** Müşteriye önerilen yeni başlangıç saati; müşteri kabul edene kadar randevu eski saatindedir. */
        LocalDateTime proposedStartTime,
        /** Müşteriye önerilen yeni bitiş saati. */
        LocalDateTime proposedEndTime,
        /** Önerinin atandığı berberin ID'si. */
        Long proposedStaffId,
        /** Önerinin atandığı berberin adı. */
        String proposedStaffName,
        /** Önerinin geçerlilik süresi. */
        LocalDateTime proposalExpiresAt,
        /** Müşterinin randevu sayfası ({publicBaseUrl}/r/{token}): işletme öneriyi/hatırlatmayı WhatsApp'tan bu linkle gönderir. */
        String manageUrl,
        /** Müşterinin bu randevu saati için WhatsApp cevabı: GELIYORUM, GELEMIYORUM, BASKA_GUN; cevap yoksa ya da randevu taşındıysa null. */
        String customerReply
) {
    public record ServiceBrief(Long id, String name, BigDecimal price, Integer durationMinutes) {
    }
}
