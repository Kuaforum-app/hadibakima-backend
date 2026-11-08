package com.bunyaminbanazili.berberrandevusistemi.sms;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/** SMS'i işlem kaydedildikten sonra arka planda gönderir (berberin "Onayla" düğmesi beklemez). */
@Component
public class SmsDispatcher {

    private static final Logger log = LoggerFactory.getLogger(SmsDispatcher.class);

    private static final int MAX_ATTEMPTS = 3;
    private static final long[] RETRY_DELAYS_MS = {5_000L, 15_000L};

    private final SmsGateway gateway;

    public SmsDispatcher(SmsGateway gateway) {
        this.gateway = gateway;
    }

    @Async
    @TransactionalEventListener(fallbackExecution = true)
    public void on(SmsMessage message) {
        String maskedPhone = maskPhone(message.phone());
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                if (gateway.send(message)) {
                    return;
                }
                log.warn("SMS gönderilemedi (deneme {}/{}), telefon: {}", attempt, MAX_ATTEMPTS, maskedPhone);
            } catch (Exception ex) {
                log.warn("SMS gönderimi sırasında hata (deneme {}/{}), telefon: {}, hata: {}",
                        attempt, MAX_ATTEMPTS, maskedPhone, ex.getClass().getSimpleName());
            }
            if (attempt < MAX_ATTEMPTS) {
                try {
                    Thread.sleep(RETRY_DELAYS_MS[attempt - 1]);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    log.error("SMS tekrar denemesi kesildi, telefon: {}", maskedPhone);
                    return;
                }
            }
        }
        log.error("SMS {} denemede gönderilemedi, telefon: {}", MAX_ATTEMPTS, maskedPhone);
    }

    private static String maskPhone(String phone) {
        if (phone == null || phone.length() <= 4) {
            return "****";
        }
        return "****" + phone.substring(phone.length() - 4);
    }
}
