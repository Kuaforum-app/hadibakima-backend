package com.bunyaminbanazili.berberrandevusistemi.notification;

import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus;
import com.bunyaminbanazili.berberrandevusistemi.notification.whatsapp.CustomerMessageSender;
import com.bunyaminbanazili.berberrandevusistemi.repository.AppointmentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
 * 3) Onaylı randevudan 2 saat önce personele hatırlatma gönderir (müşteriye WhatsApp'tan hatırlatsın diye). PRO'da otomatik WhatsApp çalışıyorsa bu bildirim gitmez (CustomerMessageSender.handlesReminder).
 * 4) Müşterinin yanıt vermediği saat değişikliği isteğinde randevuyu iptal eder (eski saat zaten başkasına açılmıştı).
 */
@Component
public class RequestJobs {

    public static final String EXPIRED_REASON = "İşletme isteğe zamanında yanıt veremedi";
    /** Müşteri saat değişikliği isteğine süresinde yanıt vermedi (kullanıcı kararı 17 Ara: randevu iptal olur). */
    public static final String PROPOSAL_EXPIRED_REASON = "Saat değişikliği isteğine yanıt verilmedi";

    /** Onaylı randevudan kaç dakika önce personele hatırlatma gider. */
    public static final int STAFF_REMINDER_MINUTES = 120;
    /**
     * Hatırlatma yalnız randevuya 2 saat ile (2 saat eksi bu kadar dakika) kala gönderilir. Böylece 2 saatten kısa
     * süre kala onaylanan randevuya geç hatırlatma gitmez. Sunucu bu süreden uzun kapalı kalırsa o hatırlatma atlanır.
     */
    static final int STAFF_REMINDER_WINDOW_MINUTES = 10;

    private static final Logger log = LoggerFactory.getLogger(RequestJobs.class);

    private final AppointmentRepository appointments;
    private final NotificationService notifications;
    private final AppProperties props;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final CustomerMessageSender customerMessages;

    public RequestJobs(AppointmentRepository appointments, NotificationService notifications,
                       AppProperties props, Clock clock,
                       PlatformTransactionManager transactionManager,
                       CustomerMessageSender customerMessages) {
        this.tx = new TransactionTemplate(transactionManager);
        this.appointments = appointments;
        this.notifications = notifications;
        this.props = props;
        this.clock = clock;
        this.customerMessages = customerMessages;
    }

    @Scheduled(fixedDelayString = "${app.requests.check-interval-ms:60000}", initialDelayString = "${app.requests.check-interval-ms:60000}")
    public void tick() {
        if (!props.requestJobsEnabled()) return;
        LocalDateTime now = LocalDateTime.now(clock);
        step("remindPending", () -> remindPending(now));
        step("expireProposals", () -> expireProposals(now));
        step("expireOverdue", () -> expireOverdue(now));
        step("remindUpcoming", () -> remindUpcoming(now));
    }

    /** Aynı sınıf içinden çağrıda @Transactional devreye girmez: her adım kendi işleminde çalışır, biri hata verse de diğerleri sürer. */
    private void step(String name, Runnable work) {
        try {
            tx.executeWithoutResult(s -> work.run());
        } catch (RuntimeException e) {
            log.error("Zamanlanmış adım başarısız: {}", name, e);
        }
    }

    /** Personel hatırlatması gönderilen randevu sayısını döner (otomatik WhatsApp'ın üstlendikleri sayılmaz, yine de işaretlenir). */
    @Transactional
    public int remindUpcoming(LocalDateTime now) {
        LocalDateTime until = now.plusMinutes(STAFF_REMINDER_MINUTES);
        List<Appointment> list = appointments.findConfirmedNeedingStaffReminder(
                until.minusMinutes(STAFF_REMINDER_WINDOW_MINUTES), until);
        int sent = 0;
        for (Appointment a : list) {
            a.setStaffReminderFor(a.getStartTime());
            // PRO'da müşteriye otomatik WhatsApp hatırlatması gidiyorsa personele ayrıca bildirim gitmez (müşteriye iki mesaj gitmesin)
            if (customerMessages.handlesReminder(a)) continue;
            notifications.upcomingReminder(a);
            sent++;
        }
        return sent;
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
            notifications.changed(a);
        }
        return list.size();
    }

    /** Süresi dolmuş önerileri temizler ve bildirim gönderir; etkilenen sayısını döner. */
    @Transactional
    public int expireProposals(LocalDateTime now) {
        List<Appointment> list = appointments.findExpiredProposals(now);
        for (Appointment a : list) {
            boolean wasHeld = a.getStatus() == AppointmentStatus.PENDING;
            a.clearProposal();
            // Eski saat öneriyle birlikte başkasına açıldı; cevap gelmediyse randevu iptal olur (kullanıcı kararı 17 Ara).
            if (wasHeld) {
                a.setStatus(AppointmentStatus.CANCELED);
                a.setRejectReason(PROPOSAL_EXPIRED_REASON);
            }
            notifications.proposalExpired(a);
        }
        return list.size();
    }
}
