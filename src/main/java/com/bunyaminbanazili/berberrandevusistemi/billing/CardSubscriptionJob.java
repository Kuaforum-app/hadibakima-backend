package com.bunyaminbanazili.berberrandevusistemi.billing;

import com.bunyaminbanazili.berberrandevusistemi.billing.iyzico.IyzicoProperties;
import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/** Kart aboneliği saatlik eşitleme işi ve eşitleme isteği dinleyicisi. */
@Component
public class CardSubscriptionJob {

    private static final Logger log = LoggerFactory.getLogger(CardSubscriptionJob.class);

    private final CardSubscriptionSync sync;
    private final AppProperties props;
    private final IyzicoProperties iyzico;

    public CardSubscriptionJob(CardSubscriptionSync sync, AppProperties props, IyzicoProperties iyzico) {
        this.sync = sync;
        this.props = props;
        this.iyzico = iyzico;
    }

    /** Her saat başı 5 geçe açık kart aboneliklerini eşitler. iyzico yavaşlarsa diğer zamanlanmış işler beklemesin. */
    @Async
    @Scheduled(cron = "0 5 * * * *", zone = "Europe/Istanbul")
    public void hourly() {
        if (!props.requestJobsEnabled() || !iyzico.active()) return;
        sync.syncAll();
    }

    /** Eşitleme isteği kaydedildikten sonra iyzico ile eşitler; olmazsa saatlik iş dener. */
    @Async
    @TransactionalEventListener(fallbackExecution = true)
    public void on(CardSyncRequested e) {
        try {
            sync.sync(e.id(), false);
        } catch (RuntimeException ex) {
            log.warn("Kart aboneliği şimdi eşitlenemedi, saatlik iş deneyecek: id={}", e.id());
        }
    }
}
