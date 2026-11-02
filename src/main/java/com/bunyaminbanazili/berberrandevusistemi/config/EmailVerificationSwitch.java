package com.bunyaminbanazili.berberrandevusistemi.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * E-posta doğrulaması kapalıyken (app.email-verification-required=false) açılışta,
 * daha önce kaydolup kodu girmemiş hesapları doğrulanmış sayar ve bu yüzden kapalı kalan
 * işletme sayfalarını yayına alır. Yönetici tarafından kapatılan sayfalara dokunmaz
 * (onların sahibi zaten doğrulanmıştır).
 */
@Component
@Order(100)
public class EmailVerificationSwitch implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(EmailVerificationSwitch.class);

    private final AppProperties props;
    private final JdbcTemplate jdbc;

    public EmailVerificationSwitch(AppProperties props, JdbcTemplate jdbc) {
        this.props = props;
        this.jdbc = jdbc;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (props.emailVerificationRequired()) return;
        int published = jdbc.update("UPDATE businesses SET published = TRUE WHERE published = FALSE AND id IN "
                + "(SELECT business_id FROM staff WHERE role = 'OWNER' AND email_verified_at IS NULL)");
        int verified = jdbc.update("UPDATE staff SET email_verified_at = CURRENT_TIMESTAMP WHERE email_verified_at IS NULL");
        if (verified > 0 || published > 0) {
            log.info("E-posta doğrulaması kapalı: {} hesap doğrulanmış sayıldı, {} işletme sayfası yayına alındı",
                    verified, published);
        }
    }
}
