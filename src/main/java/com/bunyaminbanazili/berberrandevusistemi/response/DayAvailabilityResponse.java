package com.bunyaminbanazili.berberrandevusistemi.response;

import java.time.LocalDate;

/**
 * Takvimde günleri gri/aktif göstermek için.
 *
 * @param reason gün neden seçilemiyor (müsaitse null):
 *               {@code FULL} dolu · {@code CLOSED} kapalı gün / izin · {@code ENDED} bugünün mesaisi bitti ·
 *               {@code UNAVAILABLE} randevuya kapalı (abonelik bitmiş ya da rezervasyon aralığı dışı)
 */
public record DayAvailabilityResponse(LocalDate date, boolean available, int freeSlotCount, String reason) {

    public static final String FULL = "FULL";
    public static final String CLOSED = "CLOSED";
    public static final String ENDED = "ENDED";
    public static final String UNAVAILABLE = "UNAVAILABLE";
}
