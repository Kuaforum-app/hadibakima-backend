package com.bunyaminbanazili.berberrandevusistemi.sms;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/** SMS'i işlem kaydedildikten sonra arka planda gönderir (berberin "Onayla" düğmesi beklemez). */
@Component
public class SmsDispatcher {

    private final SmsGateway gateway;

    public SmsDispatcher(SmsGateway gateway) {
        this.gateway = gateway;
    }

    @Async
    @TransactionalEventListener(fallbackExecution = true)
    public void on(SmsMessage message) {
        gateway.send(message);
    }
}
