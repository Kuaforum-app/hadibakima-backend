package com.bunyaminbanazili.berberrandevusistemi.notification.whatsapp;

import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.repository.CustomerMessageRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/**
 * Müşteriye WhatsApp mesajları (dakikada bir): onay, randevu günü sabahı hatırlatma, 2 saat kala hatırlatma (müşteri cevap vermediyse). Kural: kullanıcı kararı 3 Ara (whatsapp-bildirim notu).
 */
@Component
public class CustomerMessageJobs {

    public static final LocalTime DAY_REMINDER_FROM = LocalTime.of(8, 0);
    public static final int REMINDER_MINUTES = 120;
    static final int REMINDER_WINDOW_MINUTES = 10;

    private static final Logger log = LoggerFactory.getLogger(CustomerMessageJobs.class);

    private final CustomerMessageRepository messages;
    private final CustomerMessageSender sender;
    private final AppProperties props;
    private final Clock clock;
    private final TransactionTemplate tx;

    public CustomerMessageJobs(CustomerMessageRepository messages, CustomerMessageSender sender,
                               AppProperties props, Clock clock,
                               PlatformTransactionManager transactionManager) {
        this.tx = new TransactionTemplate(transactionManager);
        this.messages = messages;
        this.sender = sender;
        this.props = props;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${app.requests.check-interval-ms:60000}", initialDelayString = "${app.requests.check-interval-ms:60000}")
    public void tick() {
        if (!props.requestJobsEnabled()) return;
        LocalDateTime now = LocalDateTime.now(clock);
        step("confirmations", () -> confirmations(now));
        step("dayReminders", () -> dayReminders(now));
        step("twoHourReminders", () -> twoHourReminders(now));
    }

    /** Her adım kendi işleminde; biri hata verse de diğerleri sürer. */
    private void step(String name, Runnable work) {
        try {
            tx.executeWithoutResult(s -> work.run());
        } catch (RuntimeException e) {
            log.error("Zamanlanmış adım başarısız: {}", name, e);
        }
    }

    /** Onay mesajı gönderilen randevu sayısını döner. */
    @Transactional
    public int confirmations(LocalDateTime now) {
        List<Appointment> list = messages.findMessageCandidates(
                "CONFIRMATION", now.plusMinutes(30), now.plusYears(2));
        for (Appointment a : list) {
            sender.send(a, "CONFIRMATION");
        }
        return list.size();
    }

    /** Randevu günü sabahı hatırlatma gönderilen randevu sayısını döner. */
    @Transactional
    public int dayReminders(LocalDateTime now) {
        if (now.toLocalTime().isBefore(DAY_REMINDER_FROM)) return 0;
        List<Appointment> list = messages.findMessageCandidates(
                "REMINDER_DAY", now.plusMinutes(REMINDER_MINUTES), now.toLocalDate().atTime(LocalTime.MAX));
        int count = 0;
        for (Appointment a : list) {
            if (messages.existsByAppointmentIdAndTypeAndAppointmentStartAndCreatedAtGreaterThanEqual(
                    a.getId(), "CONFIRMATION", a.getStartTime(), now.toLocalDate().atStartOfDay())) {
                continue;
            }
            sender.send(a, "REMINDER_DAY");
            count++;
        }
        return count;
    }

    /** 2 saat kala hatırlatma gönderilen randevu sayısını döner. */
    @Transactional
    public int twoHourReminders(LocalDateTime now) {
        LocalDateTime until = now.plusMinutes(REMINDER_MINUTES);
        List<Appointment> list = messages.findMessageCandidates(
                "REMINDER_2H", until.minusMinutes(REMINDER_WINDOW_MINUTES), until);
        int count = 0;
        for (Appointment a : list) {
            if (messages.existsByAppointmentIdAndTypeAndAppointmentStart(
                    a.getId(), "REPLY", a.getStartTime())) {
                continue;
            }
            sender.send(a, "REMINDER_2H");
            count++;
        }
        return count;
    }
}
