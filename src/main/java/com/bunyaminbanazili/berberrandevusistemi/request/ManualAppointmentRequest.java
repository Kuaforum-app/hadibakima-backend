package com.bunyaminbanazili.berberrandevusistemi.request;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Berberin panelden eklediği randevu (telefonla arayan, dükkana gelen, kendi müşterisi).
 * Çalışma saatleri dışına da eklenebilir; sadece başka randevu/kapalı saatle çakışamaz.
 *
 * @param staffId          Boşsa giriş yapan berbere yazılır. Sadece işletme sahibi başka berbere yazabilir.
 * @param customerName     İsteğe bağlı: boşsa "Müşteri" yazılır (kapıdan gelen müşteri için hızlı kayıt).
 * @param customerPhone    İsteğe bağlı (dükkana gelen müşterinin numarası alınmayabilir).
 * @param durationMinutes  Randevu süresi (en az 30 dk), berber belirler.
 * @param totalPrice       İsteğe bağlı: hizmetlerin toplam fiyatı yerine bu fiyat (indirim vb.).
 * @param whatsappOptOut   true ise müşteriye otomatik WhatsApp onay/hatırlatma gitmez (işletme elle eklerken kapattı, 20 Ara). Boş = gider.
 */
public record ManualAppointmentRequest(
        Long staffId,
        @NotEmpty(message = "En az bir hizmet seçmelisiniz") List<Long> serviceIds,
        @NotNull(message = "Randevu saati seçmelisiniz") LocalDateTime startTime,
        @Size(max = 80) String customerName,
        String customerPhone,
        @Size(max = 500) String note,
        @NotNull(message = "Süre boş bırakılamaz")
        @Min(value = 30, message = "Randevu süresi en az 30 dakika olmalı")
        @Max(value = 480, message = "Randevu süresi en fazla 8 saat olabilir") Integer durationMinutes,
        @DecimalMin("0") BigDecimal totalPrice,
        Boolean whatsappOptOut
) {
}
