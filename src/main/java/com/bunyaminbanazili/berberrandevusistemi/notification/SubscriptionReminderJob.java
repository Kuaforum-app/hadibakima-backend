package com.bunyaminbanazili.berberrandevusistemi.notification;

import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.CardSubscription;
import com.bunyaminbanazili.berberrandevusistemi.entity.CustomerMessage;
import com.bunyaminbanazili.berberrandevusistemi.enums.BillingPeriod;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.CardSubscriptionRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.CustomerMessageRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Paket bitiş uyarısı: her sabah paketi 7 gün sonra, yarın ya da dün biten aktif işletmenin sahibine bildirim gider.
 * Günde bir kez çalıştığı için aynı uyarı iki kez gitmez; sunucu o saatte kapalıysa o günün uyarısı atlanır
 * (uygulamadaki not yine görünür). Kartı kayıtlı olana "bitiyor" değil "yenileniyor" denir; yenileme haberi
 * WhatsApp/e-posta ile de gider.
 */
@Component
public class SubscriptionReminderJob {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionReminderJob.class);

    public static final List<Integer> DAYS_BEFORE = List.of(7, 1);

    private final BusinessRepository businesses;
    private final CardSubscriptionRepository cards;
    private final CustomerMessageRepository messages;
    private final NotificationService notifications;
    private final AppProperties props;
    private final Clock clock;
    private final TransactionTemplate tx;

    public SubscriptionReminderJob(BusinessRepository businesses, CardSubscriptionRepository cards,
                                   CustomerMessageRepository messages, NotificationService notifications,
                                   AppProperties props, Clock clock,
                                   PlatformTransactionManager transactionManager) {
        this.tx = new TransactionTemplate(transactionManager);
        this.businesses = businesses;
        this.cards = cards;
        this.messages = messages;
        this.notifications = notifications;
        this.props = props;
        this.clock = clock;
    }

    @Scheduled(cron = "0 0 10 * * *", zone = "Europe/Istanbul")
    public void daily() {
        if (!props.requestJobsEnabled()) return;
        remind(LocalDate.now(clock));
    }

    /** Uyarı gönderilen işletme sayısını döner. */
    public int remind(LocalDate today) {
        List<LocalDate> days = new ArrayList<>();
        for (int d : DAYS_BEFORE) days.add(today.plusDays(d));
        days.add(today.minusDays(1));
        List<Long> ids = businesses.findByActiveTrueAndSubscriptionEndsAtIn(days).stream()
                .map(Business::getId)
                .toList();
        int sent = 0;
        for (Long id : ids) {
            try {
                Integer result = tx.execute(status -> {
                    Business b = businesses.findByIdForUpdate(id).orElse(null);
                    if (b == null || !b.isActive()) return 0;
                    LocalDate endsAt = b.getSubscriptionEndsAt();
                    if (endsAt == null || !days.contains(endsAt)) return 0;

                    int d = (int) ChronoUnit.DAYS.between(today, endsAt);
                    CardSubscription card = cards.findByBusinessIdOrderByIdDesc(b.getId()).stream()
                            .filter(CardSubscription::willRenew)
                            .findFirst()
                            .orElse(null);
                    if (card == null || d < 0) {
                        notifications.subscriptionReminder(b, d);
                        return 1;
                    } else if (d == 1 || (d == 7 && (b.isTrial() || card.getPeriod() == BillingPeriod.YILLIK))) {
                        String type = "RENEWAL_" + d;
                        LocalDateTime start = endsAt.atStartOfDay();
                        if (messages.existsByBusinessIdAndTypeAndAppointmentStart(id, type, start)) {
                            return 0;
                        }
                        notifications.renewalReminder(b, d);
                        LocalDateTime now = LocalDateTime.now(clock);
                        CustomerMessage m = new CustomerMessage();
                        m.setBusinessId(id);
                        m.setType(type);
                        m.setAppointmentStart(start);
                        m.setStatus("PENDING");
                        m.setCreatedAt(now);
                        m.setUpdatedAt(now);
                        messages.save(m);
                        return 1;
                    }
                    return 0;
                });
                if (result != null) sent += result;
            } catch (RuntimeException e) {
                log.error("Paket bitiş uyarısı gönderilemedi: businessId={}", id, e);
            }
        }
        return sent;
    }
}
