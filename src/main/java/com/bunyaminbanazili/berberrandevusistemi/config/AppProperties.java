package com.bunyaminbanazili.berberrandevusistemi.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/** application.properties içindeki "app.*" ayarları. */
@ConfigurationProperties(prefix = "app")
public record AppProperties(
        String publicBaseUrl,
        List<String> corsAllowedOrigins,
        String timezone,
        int slotMinutes,
        int bookingWindowDays,
        int cancelMinHours,
        int maxActiveBookingsPerPhone,
        /** Uygulamadan kendi kaydolan işletmenin ücretsiz deneme süresi (gün). */
        int trialDays,
        String uploadDir,
        boolean seedDemo,
        Admin admin,
        Push push,
        Requests requests,
        Mail mail,
        RateLimit rateLimit,
        Retention retention,
        Sms sms,
        /**
         * true: kayıt / davetle katılmada e-postaya doğrulama kodu gider, doğrulanana kadar işletme sayfası kapalıdır.
         * false (şimdilik varsayılan): hesaplar doğrudan doğrulanmış sayılır, sayfa hemen yayında.
         */
        boolean emailVerificationRequired
) {
    public record Admin(String email, String password) {
    }

    /** Berberin telefonuna anlık bildirim (Expo push servisi üzerinden FCM / APNs). */
    public record Push(boolean enabled, String expoAccessToken) {
    }

    /**
     * Bekleyen isteklerin takibi.
     * reminderMinutesBefore: istek saatine bu kadar dakika kala hâlâ yanıtlanmadıysa berbere hatırlatma gider.
     * Saati geçen bekleyen istek otomatik olarak düşer (müşteri "işletme yanıt veremedi" görür).
     */
    public record Requests(boolean jobsEnabled, int reminderMinutesBefore) {
    }

    /** Doğrulama / şifre sıfırlama e-postalarının gönderen adresi. */
    public record Mail(String from, String senderName) {
    }

    /**
     * IP başına hız sınırları, "istek/dakika" biçiminde (örn. "10/5" = 5 dakikada en fazla 10 istek).
     */
    public record RateLimit(boolean enabled, String login, String register, String passwordReset,
                            String emailCode, String booking, String cancel, String publicRead) {
    }

    /**
     * Müşteriye SMS. provider: "netgsm" ya da "log" (göndermez, sunucu günlüğüne yazar).
     * header: sağlayıcıda onaylı gönderici adı (SMS başlığı). reminderHoursBefore: hatırlatma kaç saat önce.
     */
    public record Sms(boolean enabled, String provider, String username, String password, String header,
                      int reminderHoursBefore) {
    }

    public boolean smsEnabled() {
        return sms != null && sms.enabled();
    }

    public int smsReminderHoursBefore() {
        return sms != null && sms.reminderHoursBefore() > 0 ? sms.reminderHoursBefore() : 3;
    }

    /** KVKK: müşteri kişisel verisi (ad, telefon, not) randevudan bu kadar ay sonra anonimleştirilir. */
    public record Retention(int customerDataMonths) {
    }

    public int customerDataMonths() {
        return retention != null && retention.customerDataMonths() > 0 ? retention.customerDataMonths() : 24;
    }

    public boolean adminEnabled() {
        return admin != null && admin.email() != null && !admin.email().isBlank()
                && admin.password() != null && !admin.password().isBlank();
    }

    public boolean pushEnabled() {
        return push != null && push.enabled();
    }

    public int reminderMinutesBefore() {
        return requests != null && requests.reminderMinutesBefore() > 0 ? requests.reminderMinutesBefore() : 90;
    }

    public boolean requestJobsEnabled() {
        return requests == null || requests.jobsEnabled();
    }
}
