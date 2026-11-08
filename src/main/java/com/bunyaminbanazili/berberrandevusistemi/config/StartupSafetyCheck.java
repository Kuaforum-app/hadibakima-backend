package com.bunyaminbanazili.berberrandevusistemi.config;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * Canlıda bilinen/zayıf ayarlarla açılmayı engeller. "dev" profilinde sadece uyarır.
 * Sorun varsa uygulama açılmaz ve neyin düzeltileceği yazılır.
 */
@Component
public class StartupSafetyCheck {

    private static final Logger log = LoggerFactory.getLogger(StartupSafetyCheck.class);

    /** Depoda duran geliştirme anahtarı: canlıda asla kullanılmamalı. */
    static final String DEV_JWT_SECRET = "0767e528e48592ea99be7b91e4f8af753f3b55bbb6cd23573a44290d048a32cf";
    static final String DEV_ADMIN_PASSWORD = "admin12345";

    private final AppProperties props;
    private final Environment env;
    private final String jwtSecret;
    private final String mailHost;
    private final boolean enabled;

    public StartupSafetyCheck(AppProperties props, Environment env,
                              @Value("${jwt.secret}") String jwtSecret,
                              @Value("${spring.mail.host:}") String mailHost,
                              @Value("${app.startup-check.enabled:true}") boolean enabled) {
        this.props = props;
        this.env = env;
        this.jwtSecret = jwtSecret;
        this.mailHost = mailHost;
        this.enabled = enabled;
    }

    @PostConstruct
    void check() {
        if (!enabled) return;
        List<String> problems = problems();
        if (problems.isEmpty()) return;
        if (env.acceptsProfiles(Profiles.of("dev"))) {
            log.warn("GELİŞTİRME MODU (dev profili) — canlıda düzeltilmesi gerekenler:\n - {}", String.join("\n - ", problems));
            return;
        }
        throw new IllegalStateException("Güvensiz ayarlarla açılmıyor. Düzeltin:\n - " + String.join("\n - ", problems));
    }

    List<String> problems() {
        List<String> p = new ArrayList<>();
        if (DEV_JWT_SECRET.equals(jwtSecret)) {
            p.add("JWT_SECRET geliştirme anahtarı. Yeni üretin: openssl rand -base64 48");
        } else if (secretBytes(jwtSecret) < 32) {
            p.add("JWT_SECRET en az 32 byte olmalı (base64). Üretmek için: openssl rand -base64 48");
        }
        if (props.seedDemo()) {
            p.add("SEED_DEMO açık: örnek işletme ve bilinen şifreli hesaplar oluşturulur. Canlıda false olmalı.");
        }
        if (props.adminEnabled()) {
            String pw = props.admin().password();
            if (DEV_ADMIN_PASSWORD.equals(pw) || pw.length() < 12) {
                p.add("ADMIN_PASSWORD en az 12 karakter ve varsayılandan farklı olmalı.");
            }
        }
        if (mailHost == null || mailHost.isBlank()) {
            p.add("MAIL_HOST tanımlı değil: kayıt doğrulama ve şifre sıfırlama kodları e-postayla gitmez.");
        }
        if (props.publicBaseUrl() == null || !props.publicBaseUrl().startsWith("https://")) {
            p.add("PUBLIC_BASE_URL https:// ile başlamalı (QR kodu bu adresi gösterir).");
        }
        if (props.smsEnabled()) {
            AppProperties.Sms sms = props.sms();
            String provider = sms.provider();
            if (!"netgsm".equalsIgnoreCase(provider)) {
                String shown = (provider == null || provider.isBlank()) ? "log" : provider;
                p.add("SMS_PROVIDER ayarlı değil (şu an: " + shown
                        + "): randevu onay ve hatırlatma SMS'leri müşteriye gitmez. Canlıda netgsm olmalı ya da SMS_ENABLED=false yapın.");
            } else {
                List<String> missing = new ArrayList<>();
                if (sms.username() == null || sms.username().isBlank()) missing.add("SMS_USERNAME");
                if (sms.password() == null || sms.password().isBlank()) missing.add("SMS_PASSWORD");
                if (sms.header() == null || sms.header().isBlank()) missing.add("SMS_HEADER");
                if (!missing.isEmpty()) {
                    p.add("SMS sağlayıcı netgsm ama şu ayarlar eksik: " + String.join(", ", missing)
                            + ". Bu değerler olmadan SMS gönderilemez.");
                }
            }
        }
        return p;
    }

    private static int secretBytes(String secret) {
        try {
            return Base64.getDecoder().decode(secret).length;
        } catch (IllegalArgumentException e) {
            return 0;
        }
    }
}
