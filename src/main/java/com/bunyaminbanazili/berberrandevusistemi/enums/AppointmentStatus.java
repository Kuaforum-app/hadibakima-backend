package com.bunyaminbanazili.berberrandevusistemi.enums;

import java.util.EnumSet;
import java.util.Set;

public enum AppointmentStatus {
    /**
     * Müşterinin randevu isteği. Berber süreyi belirleyip onaylayana kadar bekler.
     * Saati kapatmaz: aynı saate birden fazla istek gelebilir.
     */
    PENDING,
    /** Berber onayladı ve süreyi belirledi; saat artık dolu. */
    CONFIRMED,
    /** Hizmet verildi (ciroya yansır). */
    COMPLETED,
    /** Müşteri iptal etti (veya berber onaylı randevuyu iptal etti). */
    CANCELED,
    /** Berber isteği kabul etmedi. */
    REJECTED,
    /** Müşteri gelmedi. */
    NO_SHOW;

    /** Takvimde saati kapatan durumlar (bekleyen istekler kapatmaz). */
    public static final Set<AppointmentStatus> BLOCKING = EnumSet.of(CONFIRMED, COMPLETED, NO_SHOW);

    /**
     * Durum güncelleme ucuyla izin verilen geçişler.
     * PENDING -> CONFIRMED geçişi sadece onay ucuyla (süre belirlenerek) yapılır.
     */
    public boolean canMoveTo(AppointmentStatus next) {
        if (this == next) return false;
        return switch (this) {
            case PENDING -> next == REJECTED || next == CANCELED;
            case CONFIRMED -> next == COMPLETED || next == CANCELED || next == NO_SHOW;
            // Yanlışlıkla işaretlemeyi düzeltebilmek için
            case COMPLETED -> next == NO_SHOW || next == CONFIRMED;
            case NO_SHOW -> next == COMPLETED || next == CONFIRMED;
            case CANCELED, REJECTED -> false;
        };
    }

    /** Henüz sonuçlanmamış (bekleyen veya onaylı) randevu. */
    public boolean isActive() {
        return this == PENDING || this == CONFIRMED;
    }
}
