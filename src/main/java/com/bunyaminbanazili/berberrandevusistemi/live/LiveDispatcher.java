package com.bunyaminbanazili.berberrandevusistemi.live;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/** Olayı işlem başarıyla bittikten sonra gönderir (geri alınan değişiklik uygulamaya yansımasın). */
@Component
public class LiveDispatcher {

    private final LiveHub hub;

    public LiveDispatcher(LiveHub hub) {
        this.hub = hub;
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void on(LiveEvent e) {
        hub.publish(e);
    }
}
