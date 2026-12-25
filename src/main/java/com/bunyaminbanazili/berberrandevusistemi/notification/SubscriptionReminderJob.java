package com.bunyaminbanazili.berberrandevusistemi.notification;

import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.CardSubscription;
import com.bunyaminbanazili.berberrandevusistemi.enums.BillingPeriod;
import com.bunyaminbanazili.berberrandevusistemi.enums.CardSubscriptionStatus;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.CardSubscriptionRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Paket bitiş uyarısı: her sabah paketi 7 gün sonra, yarın ya da dün biten aktif işletmenin sahibine bildirim gider.
 * Günde bir kez çalıştığı için aynı uyarı iki kez gitmez; sunucu o saatte kapalıysa o günün uyarısı atlanır
 * (uygulamadaki not yine görünür). Kartı kayıtlı olana "bitiyor" değil "yenileniyor" denir.
 */
@Component
public class SubscriptionReminderJob {

    public static final List<Integer> DAYS_BEFORE = List.of(7, 1);

    private final BusinessRepository businesses;
    private final CardSubscriptionRepository cards;
    private final NotificationService notifications;
    private final AppProperties props;
    private final Clock clock;
    private final TransactionTemplate tx;

    public SubscriptionReminderJob(BusinessRepository businesses, CardSubscriptionRepository cards,
                                   NotificationService notifications, AppProperties props, Clock clock,
                                   PlatformTransactionManager transactionManager) {
        this.tx = new TransactionTemplate(transactionManager);
        this.businesses = businesses;
        this.cards = cards;
        this.notifications = notifications;
        this.props = props;
        this.clock = clock;
    }

    @Scheduled(cron = "0 0 10 * * *", zone = "Europe/Istanbul")
    public void daily() {
        if (!props.requestJobsEnabled()) return;
        tx.execute(s -> remind(LocalDate.now(clock)));
    }

    /** Uyarı gönderilen işletme sayısını döner. */
    @Transactional
    public int remind(LocalDate today) {
        List<LocalDate> days = new ArrayList<>();
        for (int d : DAYS_BEFORE) days.add(today.plusDays(d));
        days.add(today.minusDays(1));
        List<Business> list = businesses.findByActiveTrueAndSubscriptionEndsAtIn(days);
        int sent = 0;
        for (Business b : list) {
            int d = (int) ChronoUnit.DAYS.between(today, b.getSubscriptionEndsAt());
            CardSubscription card = cards.findByBusinessIdOrderByIdDesc(b.getId()).stream()
                    .filter(CardSubscription::isRunning)
                    .filter(c -> c.getStatus() != CardSubscriptionStatus.PAST_DUE)
                    .findFirst()
                    .orElse(null);
            if (card == null || d < 0) {
                notifications.subscriptionReminder(b, d);
                sent++;
            } else if (d == 1 || (d == 7 && (b.isTrial() || card.getPeriod() == BillingPeriod.YILLIK))) {
                notifications.renewalReminder(b, d);
                sent++;
            }
        }
        return sent;
    }
}
