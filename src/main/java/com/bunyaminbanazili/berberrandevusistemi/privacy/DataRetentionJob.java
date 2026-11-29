package com.bunyaminbanazili.berberrandevusistemi.privacy;

import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.bunyaminbanazili.berberrandevusistemi.repository.AppointmentRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.NotificationLogRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * KVKK m.7: kişisel veri, işlenme amacı için gereken süreden uzun tutulmaz.
 * Her gece, saklama süresini (varsayılan 24 ay) aşan randevulardaki müşteri bilgileri anonimleştirilir;
 * bildirim kaydı (müşteri adı içerir) {@value #NOTIFICATION_LOG_DAYS} günden eskiyse silinir.
 */
@Component
public class DataRetentionJob {

    public static final String ANONYMOUS = "Silinmiş müşteri";
    public static final int NOTIFICATION_LOG_DAYS = 90;
    private static final Logger log = LoggerFactory.getLogger(DataRetentionJob.class);

    private final AppointmentRepository appointments;
    private final NotificationLogRepository notificationLogs;
    private final AppProperties props;
    private final Clock clock;
    private final TransactionTemplate tx;

    public DataRetentionJob(AppointmentRepository appointments, NotificationLogRepository notificationLogs,
                            AppProperties props, Clock clock, PlatformTransactionManager transactionManager) {
        this.tx = new TransactionTemplate(transactionManager);
        this.appointments = appointments;
        this.notificationLogs = notificationLogs;
        this.props = props;
        this.clock = clock;
    }

    @Scheduled(cron = "0 30 3 * * *", zone = "Europe/Istanbul")
    public void nightly() {
        if (!props.requestJobsEnabled()) return;
        // this.anonymize(...) proxy'yi atlar, @Transactional çalışmaz; işlemi burada açıyoruz.
        tx.execute(s -> notificationLogs.deleteOlderThan(LocalDateTime.now(clock).minusDays(NOTIFICATION_LOG_DAYS)));
        Integer n = tx.execute(s -> anonymize(LocalDateTime.now(clock)));
        if (n == null) return;
        if (n > 0) log.info("Saklama süresi dolan {} randevunun müşteri bilgisi anonimleştirildi", n);
    }

    @Transactional
    public int anonymize(LocalDateTime now) {
        return appointments.anonymizeBefore(now.minusMonths(props.customerDataMonths()), ANONYMOUS);
    }
}
