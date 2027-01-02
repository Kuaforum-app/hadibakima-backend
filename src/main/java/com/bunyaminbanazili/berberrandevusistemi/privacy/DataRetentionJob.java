package com.bunyaminbanazili.berberrandevusistemi.privacy;

import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.bunyaminbanazili.berberrandevusistemi.repository.AnnouncementRecipientRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.AppointmentRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.AppointmentReviewRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.CustomerMessageRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.CustomerRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.NotificationLogRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.SessionPackageRepository;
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
 * WhatsApp mesaj kaydı (yalnız kimlikler) {@value #CUSTOMER_MESSAGE_DAYS} günden eskiyse silinir.
 */
@Component
public class DataRetentionJob {

    public static final String ANONYMOUS = "Silinmiş müşteri";
    public static final int NOTIFICATION_LOG_DAYS = 90;
    public static final int CUSTOMER_MESSAGE_DAYS = 90;
    private static final Logger log = LoggerFactory.getLogger(DataRetentionJob.class);

    private final AppointmentRepository appointments;
    private final AppointmentReviewRepository appointmentReviews;
    private final AnnouncementRecipientRepository announcementRecipients;
    private final NotificationLogRepository notificationLogs;
    private final CustomerMessageRepository customerMessages;
    private final CustomerRepository customers;
    private final SessionPackageRepository sessionPackages;
    private final AppProperties props;
    private final Clock clock;
    private final TransactionTemplate tx;

    public DataRetentionJob(AppointmentRepository appointments, AppointmentReviewRepository appointmentReviews,
                            AnnouncementRecipientRepository announcementRecipients,
                            NotificationLogRepository notificationLogs,
                            CustomerMessageRepository customerMessages, CustomerRepository customers,
                            SessionPackageRepository sessionPackages,
                            AppProperties props, Clock clock, PlatformTransactionManager transactionManager) {
        this.tx = new TransactionTemplate(transactionManager);
        this.appointments = appointments;
        this.appointmentReviews = appointmentReviews;
        this.announcementRecipients = announcementRecipients;
        this.notificationLogs = notificationLogs;
        this.customerMessages = customerMessages;
        this.customers = customers;
        this.sessionPackages = sessionPackages;
        this.props = props;
        this.clock = clock;
    }

    @Scheduled(cron = "0 30 3 * * *", zone = "Europe/Istanbul")
    public void nightly() {
        if (!props.requestJobsEnabled()) return;
        // this.anonymize(...) proxy'yi atlar, @Transactional çalışmaz; işlemi burada açıyoruz.
        tx.execute(s -> notificationLogs.deleteOlderThan(LocalDateTime.now(clock).minusDays(NOTIFICATION_LOG_DAYS)));
        tx.execute(s -> customerMessages.deleteOlderThan(LocalDateTime.now(clock).minusDays(CUSTOMER_MESSAGE_DAYS)));
        Integer n = tx.execute(s -> anonymize(LocalDateTime.now(clock)));
        if (n == null) return;
        if (n > 0) log.info("Saklama süresi dolan {} randevunun müşteri bilgisi anonimleştirildi", n);
    }

    @Transactional
    public int anonymize(LocalDateTime now) {
        LocalDateTime cutoff = now.minusMonths(props.customerDataMonths());
        int n = appointments.anonymizeBefore(cutoff, ANONYMOUS);
        customers.deleteStaleWithoutRecentAppointments(cutoff);
        sessionPackages.anonymizeClosedBefore(cutoff, ANONYMOUS);
        appointmentReviews.anonymizeOlderThan(cutoff, ANONYMOUS);
        announcementRecipients.anonymizeOlderThan(cutoff, ANONYMOUS);
        return n;
    }
}
