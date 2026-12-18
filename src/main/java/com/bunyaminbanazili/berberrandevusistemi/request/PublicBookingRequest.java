package com.bunyaminbanazili.berberrandevusistemi.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Müşterinin QR / link üzerinden aldığı randevu.
 * staffId boş gönderilirse ("Fark etmez") o saatte müsait olan bir berbere atanır.
 */
public record PublicBookingRequest(
        Long staffId,
        @NotEmpty(message = "En az bir hizmet seçmelisiniz") List<Long> serviceIds,
        @NotNull(message = "Randevu saati seçmelisiniz") LocalDateTime startTime,
        @NotBlank(message = "Ad soyad boş bırakılamaz") @Size(max = 80) String customerName,
        @NotBlank(message = "Telefon numarası boş bırakılamaz") String customerPhone,
        @Size(max = 500) String note,
        /** Müşteri "WhatsApp'tan mesaj istemiyorum" dedi (isteğe bağlı; yoksa false). */
        Boolean whatsappOptOut
) {
}
