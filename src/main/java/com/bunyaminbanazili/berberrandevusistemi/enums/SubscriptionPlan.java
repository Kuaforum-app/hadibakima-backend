package com.bunyaminbanazili.berberrandevusistemi.enums;

/**
 * Kademeli abonelik paketleri. Personel sayısı, video ve istatistik erişimini belirler.
 * <ul>
 *   <li>BASLANGIC: en fazla 2 aktif personel, video yok, istatistik yok.</li>
 *   <li>PRO: en fazla 5 aktif personel, video var, istatistik var.</li>
 *   <li>PREMIUM: sınırsız personel, video var, istatistik var.</li>
 * </ul>
 */
public enum SubscriptionPlan {

    /** Başlangıç paketi: en fazla 2 aktif personel, video yok, istatistik yok. */
    BASLANGIC(2, false, false),

    /** Pro paket: en fazla 5 aktif personel, video var, istatistik var. */
    PRO(5, true, true),

    /** Premium paket: sınırsız personel, video var, istatistik var. */
    PREMIUM(null, true, true);

    /** İzin verilen en fazla aktif personel sayısı; null = sınırsız. */
    private final Integer maxStaff;

    /** Video yükleme izni var mı. */
    private final boolean videoAllowed;

    /** İstatistik erişimi var mı. */
    private final boolean statsAllowed;

    SubscriptionPlan(Integer maxStaff, boolean videoAllowed, boolean statsAllowed) {
        this.maxStaff = maxStaff;
        this.videoAllowed = videoAllowed;
        this.statsAllowed = statsAllowed;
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
}
