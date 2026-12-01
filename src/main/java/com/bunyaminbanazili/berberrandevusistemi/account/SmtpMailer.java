package com.bunyaminbanazili.berberrandevusistemi.account;

import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/**
 * SMTP ile gönderir (MAIL_HOST tanımlıysa Spring JavaMailSender'ı kurar).
 * Tanımlı değilse (geliştirme) e-postayı sunucu günlüğüne yazar: kodu oradan okuyabilirsin.
 */
@Component
public class SmtpMailer implements Mailer {

    private static final Logger log = LoggerFactory.getLogger(SmtpMailer.class);

    private final ObjectProvider<JavaMailSender> sender;
    private final AppProperties props;
    private final boolean configured;

    public SmtpMailer(ObjectProvider<JavaMailSender> sender, AppProperties props,
                      @Value("${spring.mail.host:}") String host) {
        this.sender = sender;
        this.props = props;
        // spring.mail.host boş da olsa Spring bir gönderici kurar; gerçekten ayarlı mı diye kendimiz bakarız
        this.configured = host != null && !host.isBlank();
    }

    @Override
    public void send(MailMessage m) {
        JavaMailSender s = configured ? sender.getIfAvailable() : null;
        if (s == null) {
            log.warn("[E-POSTA KAPALI — MAIL_HOST yok] Kime: {} | {}\n{}", m.to(), m.subject(), m.body());
            return;
        }
        try {
            SimpleMailMessage msg = new SimpleMailMessage();
            String from = props.mail() != null ? props.mail().from() : null;
            String name = props.mail() != null ? props.mail().senderName() : null;
            if (from != null && !from.isBlank()) msg.setFrom(name == null || name.isBlank() ? from : name + " <" + from + ">");
            msg.setTo(m.to());
            msg.setSubject(m.subject());
            msg.setText(m.body());
            s.send(msg);
        } catch (Exception e) {
            // Adres maskelenir: bu log Sentry'ye (yurt dışı) gider, KVKK gereği kişisel veri taşımasın
            String to = m.to() == null ? "" : m.to();
            int at = to.indexOf('@');
            String masked = at > 1 ? to.charAt(0) + "***" + to.substring(at) : "***";
            String reason = e.getMessage() == null ? e.getClass().getSimpleName()
                    : (to.isEmpty() ? e.getMessage() : e.getMessage().replace(to, masked));
            log.error("E-posta gönderilemedi ({}): {}", masked, reason);
        }
    }
}
