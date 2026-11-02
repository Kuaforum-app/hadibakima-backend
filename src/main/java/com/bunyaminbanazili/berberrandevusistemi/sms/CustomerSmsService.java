package com.bunyaminbanazili.berberrandevusistemi.sms;

import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentSource;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Müşteriye giden bilgilendirme SMS'leri. Sadece online istekler (müşteri numarasını kendisi verdi ve
 * aydınlatma metnini gördü) ve SMS'i açık işletmeler için. Reklam/kampanya içermez.
 */
@Service
public class CustomerSmsService {

    private static final Locale TR = Locale.forLanguageTag("tr-TR");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMMM EEEE", TR);

    private final AppProperties props;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public CustomerSmsService(AppProperties props, ApplicationEventPublisher events, Clock clock) {
        this.props = props;
        this.events = events;
        this.clock = clock;
    }

    public void approved(Appointment a) {
        send(a, "APPROVED", a.getBusiness().getName() + ": randevun onaylandı. " + when(a.getStartTime())
                + " (" + staff(a) + "). Detay/iptal: " + link(a));
    }

    public void rejected(Appointment a, String reason) {
        String why = reason == null || reason.isBlank() ? "" : " Not: " + shorten(reason, 60) + ".";
        send(a, "REJECTED", a.getBusiness().getName() + ": " + when(a.getStartTime())
                + " için randevu isteğin uygun değil." + why + " Başka saat: " + businessLink(a));
    }

    public void expired(Appointment a) {
        send(a, "EXPIRED", a.getBusiness().getName() + ": " + when(a.getStartTime())
                + " için isteğine zamanında yanıt verilemedi. Başka saat: " + businessLink(a));
    }

    public void canceledByBusiness(Appointment a) {
        send(a, "CANCELED", a.getBusiness().getName() + ": " + when(a.getStartTime())
                + " randevun iptal edildi. Yeni randevu: " + businessLink(a));
    }

    public void rescheduled(Appointment a) {
        send(a, "RESCHEDULED", a.getBusiness().getName() + ": randevun " + when(a.getStartTime())
                + " olarak değiştirildi. Detay/iptal: " + link(a));
    }

    public void reminder(Appointment a) {
        send(a, "REMINDER", "Hatırlatma: " + a.getBusiness().getName() + " randevun " + when(a.getStartTime())
                + ". Gelemeyeceksen: " + link(a));
    }

    private void send(Appointment a, String kind, String text) {
        if (!props.smsEnabled() || !a.getBusiness().isSmsEnabled()) return;
        if (a.getSource() != AppointmentSource.ONLINE || a.getCustomerPhone() == null) return;
        // SMS sağlayıcısı (Netgsm) sadece Türkiye numaralarına gönderir; yabancı numaralı müşteri linkinden takip eder
        if (!com.bunyaminbanazili.berberrandevusistemi.util.PhoneUtil.isTurkish(a.getCustomerPhone())) return;
        events.publishEvent(new SmsMessage(a.getCustomerPhone(), text, kind));
    }

    private String staff(Appointment a) {
        return a.getStaff().getFullName();
    }

    private String link(Appointment a) {
        return base() + "/r/" + a.getManageToken();
    }

    private String businessLink(Appointment a) {
        return base() + "/b/" + a.getBusiness().getSlug();
    }

    private String base() {
        String b = props.publicBaseUrl();
        return b.endsWith("/") ? b.substring(0, b.length() - 1) : b;
    }

    /** "bugün 14:30", "yarın 10:00", "5 Kasım Perşembe 09:00" */
    String when(LocalDateTime t) {
        LocalDate today = LocalDate.now(clock);
        String day = t.toLocalDate().equals(today) ? "bugün"
                : t.toLocalDate().equals(today.plusDays(1)) ? "yarın"
                : t.format(DAY);
        return day + " " + t.format(TIME);
    }

    private static String shorten(String s, int max) {
        String x = s.replaceAll("\\s+", " ").trim();
        return x.length() <= max ? x : x.substring(0, max - 1) + "…";
    }
}
