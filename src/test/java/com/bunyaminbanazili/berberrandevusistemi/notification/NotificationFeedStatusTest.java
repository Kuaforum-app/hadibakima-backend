package com.bunyaminbanazili.berberrandevusistemi.notification;

import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static com.bunyaminbanazili.berberrandevusistemi.notification.NotificationFeedService.State.*;
import static org.assertj.core.api.Assertions.assertThat;

/** Bildirimler ekranındaki durum etiketleri. */
class NotificationFeedStatusTest {

    final LocalDateTime now = LocalDateTime.of(2026, 11, 30, 10, 0);

    @Test
    void request_statuses() {
        assertThat(NotificationFeedService.status("REQUEST", appt(AppointmentStatus.PENDING, null), now))
                .isEqualTo(new NotificationFeedService.Status(ACTION, "Onay bekliyor"));
        assertThat(NotificationFeedService.status("REQUEST", appt(AppointmentStatus.CONFIRMED, null), now).label()).isEqualTo("Onaylandı");
        assertThat(NotificationFeedService.status("REQUEST", appt(AppointmentStatus.REJECTED, "Dolu"), now).label()).isEqualTo("Reddedildi");
        assertThat(NotificationFeedService.status("REQUEST", appt(AppointmentStatus.REJECTED, RequestJobs.EXPIRED_REASON), now).label()).isEqualTo("Süresi doldu");
        assertThat(NotificationFeedService.status("REQUEST", appt(AppointmentStatus.CANCELED, null), now).state()).isEqualTo(DONE);
    }

    @Test
    void reminder_statuses() {
        Appointment open = appt(AppointmentStatus.CONFIRMED, null);
        assertThat(NotificationFeedService.status("REMINDER", open, now).state()).isEqualTo(ACTION);

        Appointment past = appt(AppointmentStatus.CONFIRMED, null);
        past.setStartTime(now.minusHours(1));
        assertThat(NotificationFeedService.status("REMINDER", past, now))
                .isEqualTo(new NotificationFeedService.Status(INFO, "Hatırlatılmadı"));

        open.setCustomerRemindedAt(now);
        assertThat(NotificationFeedService.status("REMINDER", open, now))
                .isEqualTo(new NotificationFeedService.Status(DONE, "Hatırlatma gönderildi"));
    }

    @Test
    void withoutAppointment_isInfo() {
        assertThat(NotificationFeedService.status("STAFF_JOINED", null, now).state()).isEqualTo(INFO);
    }

    private Appointment appt(AppointmentStatus status, String rejectReason) {
        Appointment a = new Appointment();
        a.setStatus(status);
        a.setRejectReason(rejectReason);
        a.setStartTime(now.plusHours(2));
        return a;
    }
}
