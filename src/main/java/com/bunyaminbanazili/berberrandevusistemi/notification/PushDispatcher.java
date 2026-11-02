package com.bunyaminbanazili.berberrandevusistemi.notification;

import com.bunyaminbanazili.berberrandevusistemi.repository.DeviceTokenRepository;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.Set;

/**
 * Bildirimleri işlem (transaction) başarıyla kaydedildikten SONRA ve arka planda gönderir:
 * müşteri randevu isteğini gönderirken Expo'nun cevabını beklemez; kayıt geri alınırsa bildirim de gitmez.
 */
@Component
public class PushDispatcher {

    private final PushGateway gateway;
    private final DeviceTokenRepository devices;

    public PushDispatcher(PushGateway gateway, DeviceTokenRepository devices) {
        this.gateway = gateway;
        this.devices = devices;
    }

    @Async
    @TransactionalEventListener(fallbackExecution = true)
    public void on(PushMessage message) {
        if (message.tokens().isEmpty()) return;
        Set<String> invalid = gateway.send(message);
        if (!invalid.isEmpty()) devices.deleteByTokens(invalid);
    }
}
