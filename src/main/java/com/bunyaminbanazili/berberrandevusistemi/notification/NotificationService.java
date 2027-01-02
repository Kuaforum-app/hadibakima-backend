package com.bunyaminbanazili.berberrandevusistemi.notification;

import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.NotificationLog;
import com.bunyaminbanazili.berberrandevusistemi.entity.SaloonService;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.enums.StaffRole;
import com.bunyaminbanazili.berberrandevusistemi.live.LiveEvent;
import com.bunyaminbanazili.berberrandevusistemi.repository.DeviceTokenRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.NotificationLogRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Berbere giden bildirimlerin metinlerini hazırlar. Alıcılar: randevunun berberi + işletme sahibi.
 * İki kanal: telefon bildirimi (PushDispatcher, uygulama kapalıyken) ve açık uygulamaya anlık olay
 * (LiveDispatcher, WebSocket). İkisi de işlem bittikten sonra gönderilir.
 * Başlıklı her bildirim ayrıca günlük kayda yazılır (uygulamada "Bildirimler" listesi).
 */
@Service
public class NotificationService {

    private static final Locale TR = Locale.forLanguageTag("tr-TR");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMMM EEEE", TR);

    private final DeviceTokenRepository devices;
    private final ApplicationEventPublisher events;
    private final NotificationLogRepository logs;
    private final Clock clock;

    public NotificationService(DeviceTokenRepository devices, ApplicationEventPublisher events,
                               NotificationLogRepository logs, Clock clock) {
        this.devices = devices;
        this.events = events;
        this.logs = logs;
        this.clock = clock;
    }

    /** Müşteriden yeni randevu isteği geldi. */
    public void newRequest(Appointment a) {
        publish(a, "Yeni randevu isteği",
                a.getCustomerName() + " · " + when(a.getStartTime()) + " · " + services(a)
                        + (a.isStaffAssigned() ? "" : " · Personel seçilmedi, sen ata"),
                "REQUEST");
    }

    /** Müşteri randevu linkinden iptal etti. */
    public void canceledByCustomer(Appointment a) {
        publish(a, "Randevu iptal edildi",
                a.getCustomerName() + ", " + when(a.getStartTime()) + " randevusunu iptal etti. Saat tekrar açıldı.",
                "CANCELED");
    }

    /** İstek saati yaklaşıyor ama hâlâ yanıtlanmadı. */
    public void pendingReminder(Appointment a) {
        publish(a, "Yanıt bekleyen istek",
                a.getCustomerName() + " · " + when(a.getStartTime()) + " isteği hâlâ onay bekliyor. Yanıtlanmazsa saatinde düşer.",
                "REQUEST");
    }

    /** Onaylı randevuya 2 saat kaldı: personel müşteriye hatırlatma gönderebilsin. */
    public void upcomingReminder(Appointment a) {
        publish(a, a.getStartTime().format(TIME) + " · " + shortName(a.getCustomerName()),
                services(a) + " · 2 saat sonra. Hatırlatma göndermek için dokun.",
                "REMINDER");
    }

    /** "Mehmet Kaya" -> "Mehmet K." (bildirimde müşterinin tam adı görünmesin). */
    static String shortName(String fullName) {
        if (fullName == null || fullName.isBlank()) return "Müşteri";
        String[] parts = fullName.trim().split("\\s+");
        if (parts.length == 1) return parts[0];
        return parts[0] + " " + parts[parts.length - 1].charAt(0) + ".";
    }

    /** Davet koduyla yeni personel katıldı: sahibe haber ver. */
    public void staffJoined(Staff s) {
        Long businessId = s.getBusiness().getId();
        String title = "Ekibe yeni personel katıldı";
        String body = s.getFullName() + " davet koduyla katıldı. Personel ekranından görebilirsin.";
        events.publishEvent(new LiveEvent(businessId, Set.of(), "STAFF_JOINED", title, body, null, null));
        record(businessId, null, null, "STAFF_JOINED", title, body);
        Long ownerId = s.getBusiness().getStaff().stream()
                .filter(x -> x.getRole() == StaffRole.OWNER).map(x -> x.getId()).findFirst().orElse(null);
        if (ownerId == null) return;
        List<String> tokens = devices.findRecipientTokens(ownerId, businessId, StaffRole.OWNER);
        if (!tokens.isEmpty()) events.publishEvent(new PushMessage(tokens, title, body, Map.of("type", "STAFF_JOINED")));
    }

    /**
     * Bildirim göstermeden açık uygulamaların listeyi tazelemesi için (onay, ret, taşıma, manuel ekleme, süresi dolma).
     * previousStaffId: randevu başka berbere taşındıysa eski berber de haberdar olsun.
     */
    public void changed(Appointment a, Long previousStaffId) {
        events.publishEvent(new LiveEvent(a.getBusiness().getId(), recipients(a, previousStaffId), "CHANGED",
                null, null, a.getId(), a.getStartTime().toLocalDate().toString()));
    }

    public void changed(Appointment a) {
        changed(a, null);
    }

    private static Set<Long> recipients(Appointment a, Long previousStaffId) {
        Long now = a.getStaff().getId();
        return previousStaffId == null || Objects.equals(previousStaffId, now) ? Set.of(now) : Set.of(now, previousStaffId);
    }

    private void publish(Appointment a, String title, String body, String type) {
        record(a.getBusiness().getId(), a.getStaff().getId(), a.getId(), type, title, body);
        events.publishEvent(new LiveEvent(a.getBusiness().getId(), Set.of(a.getStaff().getId()), type, title, body,
                a.getId(), a.getStartTime().toLocalDate().toString()));
        List<String> tokens = devices.findRecipientTokens(a.getStaff().getId(), a.getBusiness().getId(), StaffRole.OWNER);
        if (tokens.isEmpty()) return;
        events.publishEvent(new PushMessage(tokens, title, body,
                Map.of("type", type, "appointmentId", String.valueOf(a.getId()), "date", a.getStartTime().toLocalDate().toString())));
    }

    private void record(Long businessId, Long staffId, Long appointmentId, String type, String title, String body) {
        NotificationLog n = new NotificationLog();
        n.setBusinessId(businessId);
        n.setStaffId(staffId);
        n.setAppointmentId(appointmentId);
        n.setType(type);
        n.setTitle(cut(title, 255));
        n.setBody(cut(body, 500));
        n.setCreatedAt(LocalDateTime.now(clock));
        logs.save(n);
    }

    private static String cut(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }

    /** "Bugün 14:00", "Yarın 10:30", "5 Kasım Perşembe 09:00" */
    String when(LocalDateTime t) {
        LocalDate today = LocalDate.now(clock);
        String day = t.toLocalDate().equals(today) ? "Bugün"
                : t.toLocalDate().equals(today.plusDays(1)) ? "Yarın"
                : t.format(DAY);
        return day + " " + t.format(TIME);
    }

    private static String services(Appointment a) {
        return a.getServices().stream().map(SaloonService::getName).collect(Collectors.joining(", "));
    }

    /** Müşteri önerilen yeni saati kabul etti. */
    public void proposalAccepted(Appointment a, Long previousStaffId) {
        changed(a, previousStaffId);
        publish(a, shortName(a.getCustomerName()) + " yeni saati kabul etti",
                when(a.getStartTime()) + " · " + services(a),
                "PROPOSAL_ACCEPTED");
    }

    /** Müşteri önerilen yeni saati reddetti, eski saatte kaldı. */
    public void proposalDeclined(Appointment a) {
        publish(a, shortName(a.getCustomerName()) + " eski saatte kalmak istiyor",
                when(a.getStartTime()) + " randevusu değişmedi.",
                "PROPOSAL_DECLINED");
    }

    /** Müşteri öneriye yanıt vermedi, süre doldu. */
    public void proposalExpired(Appointment a) {
        publish(a, shortName(a.getCustomerName()) + " yanıt vermedi",
                "Saat değişikliğine yanıt gelmedi, " + when(a.getStartTime()) + " randevusu iptal edildi. Gerekirse müşteriyi ara.",
                "PROPOSAL_EXPIRED");
    }

    /** Müşteri WhatsApp'tan gelemeyeceğini bildirdi ama iptal süresi geçmişti: randevu iptal edilmedi, işletme arasın. */
    public void customerCantCome(Appointment a) {
        publish(a, shortName(a.getCustomerName()) + " gelemeyeceğini bildirdi",
                when(a.getStartTime()) + " randevusu. İptal süresi geçtiği için otomatik iptal edilmedi; müşteriyi ara.",
                "CUSTOMER_CANT_COME");
    }

    /** Yönetici işletme profilini düzenledi: sahibe haber ver. */
    public void adminProfileEdited(Business b, List<String> fields) {
        String title = "HadiBakıma ekibi profilini güncelledi";
        String body = "Değişenler: " + String.join(", ", fields);
        events.publishEvent(new LiveEvent(b.getId(), Set.of(), "ADMIN_PROFILE_EDIT", title, body, null, null));
        record(b.getId(), null, null, "ADMIN_PROFILE_EDIT", title, body);
        Long ownerId = b.getStaff().stream()
                .filter(x -> x.getRole() == StaffRole.OWNER).map(x -> x.getId()).findFirst().orElse(null);
        if (ownerId == null) return;
        List<String> tokens = devices.findRecipientTokens(ownerId, b.getId(), StaffRole.OWNER);
        if (!tokens.isEmpty()) events.publishEvent(new PushMessage(tokens, title, body, Map.of("type", "ADMIN_PROFILE_EDIT")));
    }

    /** Kartından ödeme alınamadı: sahibe haber ver. iPhone'a telefon bildirimi gitmez (App Store 3.1.1). */
    public void cardPaymentFailed(Business b, LocalDate lastOpenDay) {
        toOwner(b, "SUBSCRIPTION", "Kartından ödeme alınamadı",
                "Kartının limitini ve son kullanma tarihini kontrol et; her gün yeniden deneyeceğiz. "
                        + lastOpenDay.format(DateTimeFormatter.ofPattern("d MMMM", TR))
                        + " gününe kadar alınamazsa müşterilerin randevu alamaz.", false);
    }

    /**
     * Paketin bitmesine daysLeft gün kaldı (7, 1) ya da dün bitti (-1): sahibe haber ver.
     * iPhone'a telefon bildirimi gitmez (App Store 3.1.1); uygulama içi listeyi iPhone uygulaması kendisi gizler.
     */
    public void subscriptionReminder(Business b, long daysLeft) {
        String what = b.isTrial() ? "Deneme süren" : "Paketin";
        String title;
        String body;
        if (daysLeft < 0) {
            title = what + " sona erdi";
            body = "Müşterilerin artık randevu alamıyor.";
        } else if (daysLeft == 1) {
            title = what + " yarın bitiyor";
            body = "Yarından sonra müşterilerin randevu alamaz.";
        } else {
            title = what + " " + daysLeft + " gün sonra bitiyor";
            body = "Son gün " + b.getSubscriptionEndsAt().format(DateTimeFormatter.ofPattern("d MMMM", TR))
                    + ". Sonrasında müşterilerin randevu alamaz.";
        }
        toOwner(b, "SUBSCRIPTION", title, body, false);
    }

    /** Kart aboneliği yenilenecek: sahibe haber ver. iPhone'a telefon bildirimi gitmez (App Store 3.1.1); WhatsApp/e-posta gider. */
    public void renewalReminder(Business b, long daysLeft) {
        String title = (b.isTrial() ? "Ücretsiz süren " : "Paketin ")
                + (daysLeft == 1 ? "yarın " : daysLeft + " gün sonra ")
                + (b.isTrial() ? "bitiyor" : "yenileniyor");
        toOwner(b, "SUBSCRIPTION", title, "Ücret kayıtlı kartından çekilecek.", false);
    }

    private void toOwner(Business b, String type, String title, String body, boolean iosToo) {
        events.publishEvent(new LiveEvent(b.getId(), Set.of(), type, title, body, null, null));
        record(b.getId(), null, null, type, title, body);
        Long ownerId = b.getStaff().stream()
                .filter(x -> x.getRole() == StaffRole.OWNER).map(x -> x.getId()).findFirst().orElse(null);
        if (ownerId == null) return;
        List<String> tokens = iosToo
                ? devices.findRecipientTokens(ownerId, b.getId(), StaffRole.OWNER)
                : devices.findRecipientTokensExceptIos(ownerId, b.getId(), StaffRole.OWNER);
        if (!tokens.isEmpty()) events.publishEvent(new PushMessage(tokens, title, body, Map.of("type", type)));
    }
}
