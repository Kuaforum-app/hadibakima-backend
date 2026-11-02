package com.bunyaminbanazili.berberrandevusistemi.notification;

import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus;
import com.bunyaminbanazili.berberrandevusistemi.repository.AppointmentRepository;
import com.bunyaminbanazili.berberrandevusistemi.sms.CustomerSmsService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Bekleyen isteklerin bakımı (dakikada bir):
 * 1) Saati yaklaşan ve hâlâ yanıtlanmayan istek için berbere bir kez hatırlatma gönderir.
 * 2) Saati gelmiş/geçmiş bekleyen isteği düşürür; müşteri randevu linkinde nedenini görür.
 */
@Component
public class RequestJobs {

    public static final String EXPIRED_REASON = "İşletme isteğe zamanında yanıt veremedi";

    private final AppointmentRepository appointments;
    private final NotificationService notifications;
    private final AppProperties props;
    private final Clock clock;
    private final CustomerSmsService sms;
    private final TransactionTemplate tx;

    public RequestJobs(AppointmentRepository appointments, NotificationService notifications,
                       AppProperties props, Clock clock, CustomerSmsService sms,
                       PlatformTransactionManager transactionManager) {
        this.sms = sms;
        this.tx = new TransactionTemplate(transactionManager);
        this.appointments = appointments;
        this.notifications = notifications;
        this.props = props;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${app.requests.check-interval-ms:60000}", initialDelayString = "${app.requests.check-interval-ms:60000}")
    public void tick() {
        if (!props.requestJobsEnabled()) return;
        LocalDateTime now = LocalDateTime.now(clock);
        // Aynı sınıf içinden çağrıda @Transactional devreye girmez (Spring proxy'si atlanır);
        // her adım kendi işleminde çalışsın ki değişiklikler kaydedilsin ve biri hata verirse diğerleri etkilenmesin.
        tx.executeWithoutResult(s -> remindPending(now));
        tx.executeWithoutResult(s -> expireOverdue(now));
        tx.executeWithoutResult(s -> remindCustomers(now));
    }

    /** Hatırlatma gönderilen istek sayısını döner. */
    @Transactional
    public int remindPending(LocalDateTime now) {
        List<Appointment> list = appointments.findPendingNeedingReminder(now, now.plusMinutes(props.reminderMinutesBefore()));
        for (Appointment a : list) {
            a.setReminderSentAt(now);
            notifications.pendingReminder(a);
        }
        return list.size();
    }

    /** Düşürülen istek sayısını döner. */
    @Transactional
    public int expireOverdue(LocalDateTime now) {
        List<Appointment> list = appointments.findOverduePending(now);
        for (Appointment a : list) {
            a.setStatus(AppointmentStatus.REJECTED);
            a.setRejectReason(EXPIRED_REASON);
            sms.expired(a);
            notifications.changed(a);
        }
        return list.size();
    }

    /** Onaylı randevusu yaklaşan müşteriye bir kez SMS hatırlatması (varsayılan 3 saat önce). Gönderilen sayıyı döner. */
    @Transactional
    public int remindCustomers(LocalDateTime now) {
        List<Appointment> list = appointments.findConfirmedNeedingCustomerReminder(
                now, now.plusHours(props.smsReminderHoursBefore()));
        for (Appointment a : list) {
            a.setCustomerReminderSentAt(now);
            sms.reminder(a);
        }
        return list.size();
    }
}
