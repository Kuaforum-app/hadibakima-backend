package com.bunyaminbanazili.berberrandevusistemi.response;

import java.time.LocalDateTime;

/**
 * Kapalı saat.
 *
 * @param affectedAppointments force ile kapatıldıysa bu aralıkta kalan randevu sayısı (0 = çakışma yok).
 *                             Arayüz "3 randevu bu saatte kalacak" uyarısını buradan gösterir.
 */
public record TimeBlockResponse(Long id, Long staffId, String staffName,
                                LocalDateTime startTime, LocalDateTime endTime, String reason,
                                int affectedAppointments) {
}
