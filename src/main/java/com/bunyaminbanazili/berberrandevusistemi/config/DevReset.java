package com.bunyaminbanazili.berberrandevusistemi.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;

/**
 * SADECE GELİŞTİRME: tools\sifirla.bat ile çalışır (dev profili + DEV_RESET_KEEP_OWNER ortam değişkeni).
 * Verilen e-postadaki işletme sahibi ve işletmesi dışında her şeyi siler; işletme profilini de yeni kaydolmuş
 * gibi boşaltır (ad, kısa ad, abonelik ve sahibin giriş bilgisi kalır). Uygulamayı sıfırdan sahip gözüyle denemek için.
 * Canlıda dev profili olmadığı için bu sınıf hiç yüklenmez.
 */
@Component
@Profile("dev")
@Order(Ordered.HIGHEST_PRECEDENCE)
public class DevReset implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DevReset.class);

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final String keepOwner;

    public DevReset(JdbcTemplate jdbc, PlatformTransactionManager transactionManager,
                    @Value("${app.dev.reset-keep-owner:}") String keepOwner) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(transactionManager);
        this.keepOwner = keepOwner == null ? "" : keepOwner.trim();
    }

    @Override
    public void run(String... args) {
        if (keepOwner.isEmpty()) return;
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, business_id FROM staff WHERE LOWER(email) = LOWER(?) AND role = 'OWNER'", keepOwner);
        if (rows.isEmpty()) {
            log.warn("[SIFIRLA] {} adında işletme sahibi yok; hiçbir şey silinmedi.", keepOwner);
            return;
        }
        long ownerId = ((Number) rows.get(0).get("id")).longValue();
        long businessId = ((Number) rows.get(0).get("business_id")).longValue();

        tx.executeWithoutResult(s -> {
            // Önce bağlı kayıtlar, sonra ana tablolar (yabancı anahtar sırası)
            for (String table : List.of("appointment_services", "appointments", "time_blocks", "device_tokens",
                    "account_codes", "staff_invites", "staff_services", "staff_certificates", "staff_portfolio",
                    "staff_off_days", "media_tags")) {
                int n = jdbc.update("DELETE FROM " + table);
                if (n > 0) log.info("[SIFIRLA] {}: {} kayıt silindi", table, n);
            }
            log.info("[SIFIRLA] diğer çalışanlar: {} silindi", jdbc.update("DELETE FROM staff WHERE id <> ?", ownerId));
            log.info("[SIFIRLA] hizmetler: {} silindi", jdbc.update("DELETE FROM saloon_services"));
            jdbc.update("DELETE FROM business_gallery");
            jdbc.update("DELETE FROM business_videos");
            jdbc.update("DELETE FROM business_closed_days");
            log.info("[SIFIRLA] diğer işletmeler: {} silindi", jdbc.update("DELETE FROM businesses WHERE id <> ?", businessId));

            // Yeni kaydolmuş işletme gibi: profil boş, varsayılan saatler, Pazar kapalı
            jdbc.update("""
                    UPDATE businesses SET address = NULL, bio = NULL, avatar_url = NULL, cover_image_url = NULL,
                        cover_color = NULL, instagram_url = NULL, latitude = NULL, longitude = NULL,
                        work_start_time = '09:00:00', work_end_time = '19:00:00', active = TRUE, published = TRUE
                    WHERE id = ?""", businessId);
            jdbc.update("INSERT INTO business_closed_days (business_id, day_of_week) VALUES (?, 7)", businessId);
            jdbc.update("""
                    UPDATE staff SET title = 'İşletme Sahibi', bio = NULL, avatar_url = NULL, experience_years = NULL,
                        work_start_time = NULL, work_end_time = NULL, active = TRUE, sort_order = 0
                    WHERE id = ?""", ownerId);
        });
        log.warn("[SIFIRLA] Tamam: sadece {} ve işletmesi kaldı (profil, hizmetler, randevular boş).", keepOwner);
    }
}
