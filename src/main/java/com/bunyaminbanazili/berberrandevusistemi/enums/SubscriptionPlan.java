package com.bunyaminbanazili.berberrandevusistemi.enums;

/**
 * Kademeli abonelik paketleri. Personel sayısı, video, istatistik ve sesle randevu erişimini belirler.
 * <ul>
 *   <li>BASLANGIC: en fazla 2 aktif personel, video var (20 Ara), istatistik yok, sesle randevu yok, otomatik WhatsApp mesajı yok (işletme hazır mesajı WhatsApp'tan kendisi gönderir).</li>
 *   <li>PRO: sınırsız personel, video var, istatistik var, sesle randevu var, otomatik WhatsApp onay ve hatırlatma var.</li>
 * </ul>
 */
public enum SubscriptionPlan {

    /** Başlangıç paketi: en fazla 2 aktif personel, video var (20 Ara), istatistik yok, otomatik WhatsApp mesajı yok (işletme kendisi gönderir). */
    BASLANGIC(2, true, false, false, false),

    /** Pro paketi: sınırsız personel, video var, istatistik var, otomatik WhatsApp onay ve hatırlatma var. */
    PRO(null, true, true, true, true);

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

    /** HadiBakıma hattından müşteriye otomatik WhatsApp onay ve hatırlatma (18 Ara). Kapalıysa personele "2 saat kala hatırlat" bildirimi gider. */
    private final boolean whatsappAllowed;

    SubscriptionPlan(Integer maxStaff, boolean videoAllowed, boolean statsAllowed, boolean voiceAllowed, boolean whatsappAllowed) {
        this.maxStaff = maxStaff;
        this.videoAllowed = videoAllowed;
        this.statsAllowed = statsAllowed;
        this.voiceAllowed = voiceAllowed;
        this.whatsappAllowed = whatsappAllowed;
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

    public boolean isWhatsappAllowed() {
        return whatsappAllowed;
    }
}
