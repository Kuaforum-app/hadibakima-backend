package com.bunyaminbanazili.berberrandevusistemi.account;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * E-postayı işlem kaydedildikten sonra arka planda gönderir. Böylece "şifremi unuttum" cevabı
 * e-posta kayıtlı olsa da olmasa da aynı hızda döner (hangi adreslerin kayıtlı olduğu anlaşılamaz).
 */
@Component
public class MailDispatcher {

    private final Mailer mailer;

    public MailDispatcher(Mailer mailer) {
        this.mailer = mailer;
    }

    @Async
    @TransactionalEventListener(fallbackExecution = true)
    public void on(MailMessage message) {
        mailer.send(message);
    }
}
