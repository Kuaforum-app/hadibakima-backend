package com.bunyaminbanazili.berberrandevusistemi.enums;

/**
 * Kademeli abonelik paketleri. Personel sayısı, video, istatistik ve sesle randevu erişimini belirler.
 * <ul>
 *   <li>BASLANGIC: en fazla 2 aktif personel, video yok, istatistik yok, sesle randevu yok.</li>
 *   <li>PRO: sınırsız personel, video var, istatistik var, sesle randevu var.</li>
 * </ul>
 */
public enum SubscriptionPlan {

    /** Başlangıç paketi: en fazla 2 aktif personel, video yok, istatistik yok. */
    BASLANGIC(2, false, false, false),

    /** Pro paket: sınırsız personel, video var, istatistik var. */
    PRO(null, true, true, true);

    /** İzin verilen en fazla aktif personel sayısı; null = sınırsız. */
    private final Integer maxStaff;

    /** Video yükleme izni var mı. */
    private final boolean videoAllowed;

    /** İstatistik erişimi var mı. */
    private final boolean statsAllowed;

    /**
     * Mobilde sesle randevu ekleme izni var mı. Ses telefonda çözülür, randevu MANUAL olarak
     * kaydedilir; backend bunu ayırt edemez, bu yüzden yalnız arayüz kilidi için bayraktır (10 Ara).
     */
    private final boolean voiceAllowed;

    SubscriptionPlan(Integer maxStaff, boolean videoAllowed, boolean statsAllowed, boolean voiceAllowed) {
        this.maxStaff = maxStaff;
        this.videoAllowed = videoAllowed;
        this.statsAllowed = statsAllowed;
        this.voiceAllowed = voiceAllowed;
    }

    public Integer getMaxStaff() {
        return maxStaff;
    }

    public boolean isVideoAllowed() {
        return videoAllowed;
    }

    public boolean isStatsAllowed() {
        return statsAllowed;
    }

    public boolean isVoiceAllowed() {
        return voiceAllowed;
    }
}
