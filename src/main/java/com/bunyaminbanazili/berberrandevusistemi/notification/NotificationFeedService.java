package com.bunyaminbanazili.berberrandevusistemi.notification;

import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.entity.NotificationLog;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus;
import com.bunyaminbanazili.berberrandevusistemi.repository.AppointmentRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.NotificationLogRepository;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Uygulamadaki "Bildirimler" ekranı: günün bildirim kaydı + her kaydın bugünkü durumu.
 * Yapılması gerekenler (ACTION) en üstte, hallolanlar (DONE) ve bilgi amaçlılar (INFO) altta, en yenisi önce.
 */
@Service
public class NotificationFeedService {

    public enum State { ACTION, DONE, INFO }

    public record FeedItem(Long id, String type, String title, String body, Long appointmentId, Long staffId,
                           LocalDateTime createdAt, State state, String stateLabel,
                           AppointmentStatus appointmentStatus) {
    }

    record Status(State state, String label) {
    }

    private final NotificationLogRepository logs;
    private final AppointmentRepository appointments;
    private final Clock clock;

    public NotificationFeedService(NotificationLogRepository logs, AppointmentRepository appointments, Clock clock) {
        this.logs = logs;
        this.appointments = appointments;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<FeedItem> day(CustomUserDetails user, LocalDate date) {
        LocalDate d = date != null ? date : LocalDate.now(clock);
        List<FeedItem> items = build(user, d.atStartOfDay(), d.plusDays(1).atStartOfDay());
        return items.stream()
                .sorted(Comparator.comparing((FeedItem i) -> i.state() != State.ACTION)
                        .thenComparing(FeedItem::createdAt, Comparator.reverseOrder())
                        .thenComparing(FeedItem::id, Comparator.reverseOrder()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<FeedItem> pending(CustomUserDetails user, int days) {
        int d = clamp(days, 1, 30);
        LocalDateTime now = LocalDateTime.now(clock);
        List<FeedItem> items = build(user, now.minusDays(d), now.plusSeconds(1));
        // Sadece ACTION, aynı appointmentId için en yenisi
        Map<Long, FeedItem> latestByAppt = items.stream()
                .filter(i -> i.state() == State.ACTION)
                .collect(Collectors.toMap(
                        FeedItem::appointmentId,
                        Function.identity(),
                        (a, b) -> {
                            int cmp = b.createdAt().compareTo(a.createdAt());
                            if (cmp != 0) return cmp < 0 ? a : b;
                            return b.id() > a.id() ? b : a;
                        }
                ));
        return latestByAppt.values().stream()
                .sorted(Comparator.comparing(FeedItem::createdAt, Comparator.reverseOrder())
                        .thenComparing(FeedItem::id, Comparator.reverseOrder()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<FeedItem> history(CustomUserDetails user, int days, LocalDateTime before, int limit) {
        int d = clamp(days, 1, 90);
        int l = clamp(limit, 1, 100);
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime to = (before != null && before.isBefore(now)) ? before : now.plusSeconds(1);
        List<FeedItem> items = build(user, now.minusDays(d), to);
        return items.stream()
                .filter(i -> i.state() != State.ACTION)
                .sorted(Comparator.comparing(FeedItem::createdAt, Comparator.reverseOrder())
                        .thenComparing(FeedItem::id, Comparator.reverseOrder()))
                .limit(l)
                .toList();
    }

    private List<FeedItem> build(CustomUserDetails user, LocalDateTime from, LocalDateTime to) {
        Long staffFilter = user.isOwner() ? null : user.getStaffId();
        List<NotificationLog> list = logs.findForDay(user.getBusinessId(), staffFilter, from, to);

        // Aynı randevunun aynı türdeki tekrar bildirimi (ör. istek + "hâlâ yanıt bekliyor") tek satır olsun: en yenisi kalır.
        Set<String> seen = new HashSet<>();
        List<NotificationLog> unique = new ArrayList<>();
        for (NotificationLog n : list) {
            if (n.getAppointmentId() == null || seen.add(n.getType() + ":" + n.getAppointmentId())) unique.add(n);
        }

        Set<Long> ids = unique.stream().map(NotificationLog::getAppointmentId)
                .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Map<Long, Appointment> byId = ids.isEmpty() ? Map.of()
                : appointments.findByBusinessIdAndIdIn(user.getBusinessId(), ids).stream()
                .collect(Collectors.toMap(Appointment::getId, Function.identity()));

        LocalDateTime now = LocalDateTime.now(clock);
        return unique.stream()
                .map(n -> {
                    Appointment a = n.getAppointmentId() == null ? null : byId.get(n.getAppointmentId());
                    Status s = status(n.getType(), a, now);
                    return new FeedItem(n.getId(), n.getType(), n.getTitle(), n.getBody(), n.getAppointmentId(),
                            n.getStaffId(), n.getCreatedAt(), s.state(), s.label(), a == null ? null : a.getStatus());
                })
                .toList();
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    static Status status(String type, Appointment a, LocalDateTime now) {
        if (a == null) return new Status(State.INFO, null);
        AppointmentStatus st = a.getStatus();
        return switch (type) {
            case "REQUEST" -> switch (st) {
                case PENDING -> new Status(State.ACTION, "Onay bekliyor");
                case CONFIRMED, COMPLETED, NO_SHOW -> new Status(State.DONE, "Onaylandı");
                case REJECTED -> new Status(State.DONE,
                        RequestJobs.EXPIRED_REASON.equals(a.getRejectReason()) ? "Süresi doldu" : "Reddedildi");
                case CANCELED -> new Status(State.DONE, "İptal edildi");
            };
            case "REMINDER" -> {
                if (a.getCustomerRemindedAt() != null) yield new Status(State.DONE, "Hatırlatma gönderildi");
                if (st == AppointmentStatus.CANCELED) yield new Status(State.DONE, "İptal edildi");
                if (st == AppointmentStatus.CONFIRMED && a.getStartTime().isAfter(now))
                    yield new Status(State.ACTION, "Müşteriye hatırlat");
                yield new Status(State.INFO, "Hatırlatılmadı");
            }
            case "CANCELED" -> new Status(State.INFO, "İptal edildi");
            case "PROPOSAL_ACCEPTED" -> new Status(State.DONE, "Yeni saati kabul etti");
            case "PROPOSAL_DECLINED" -> new Status(State.INFO, "Eski saatte kalıyor");
            case "PROPOSAL_EXPIRED" -> new Status(State.INFO, "Yanıt vermedi");
            // WhatsApp'tan "gelemiyorum" dedi ama iptal süresi geçmişti: randevu duruyorsa işletme müşteriyi aramalı
            case "CUSTOMER_CANT_COME" -> switch (st) {
                case CONFIRMED -> a.getStartTime().isAfter(now)
                        ? new Status(State.ACTION, "Müşteriyi ara") : new Status(State.INFO, "Saati geçti");
                case CANCELED -> new Status(State.DONE, "İptal edildi");
                case COMPLETED -> new Status(State.DONE, "Geldi");
                case NO_SHOW -> new Status(State.DONE, "Gelmedi");
                case PENDING, REJECTED -> new Status(State.INFO, null);
            };
            default -> new Status(State.INFO, null);
        };
    }
}
