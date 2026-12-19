package com.bunyaminbanazili.berberrandevusistemi.notification.whatsapp;

import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.entity.CustomerMessage;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus;
import com.bunyaminbanazili.berberrandevusistemi.notification.NotificationService;
import com.bunyaminbanazili.berberrandevusistemi.repository.AppointmentRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.CustomerMessageRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.WhatsAppOptOutRepository;
import com.bunyaminbanazili.berberrandevusistemi.service.AppointmentService;
import com.bunyaminbanazili.berberrandevusistemi.util.PhoneUtil;
import com.bunyaminbanazili.berberrandevusistemi.util.RebookLink;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Meta webhook gövdesini işler: düğme cevapları (Geliyorum / Gelemiyorum / Başka güne al) ve mesaj durumları.
 * Kurallar: kullanıcı kararı 17 Ara (whatsapp-bildirim notu).
 */
@Service
public class WhatsAppWebhookService {

    private static final Logger log = LoggerFactory.getLogger(WhatsAppWebhookService.class);

    private static final Set<String> STOP_WORDS = Set.of("istemiyorum", "bildirim istemiyorum", "dur", "stop");
    private static final Set<String> START_WORDS = Set.of("başlat", "baslat", "start");

    private final WhatsAppProperties props;
    private final AppProperties app;
    private final WhatsAppGateway gateway;
    private final CustomerMessageRepository messages;
    private final AppointmentRepository appointments;
    private final AppointmentService appointmentService;
    private final NotificationService notifications;
    private final Clock clock;
    private final WhatsAppOptOutRepository optOuts;

    public WhatsAppWebhookService(WhatsAppProperties props, AppProperties app, WhatsAppGateway gateway,
                                  CustomerMessageRepository messages, AppointmentRepository appointments,
                                  AppointmentService appointmentService, NotificationService notifications,
                                  Clock clock, WhatsAppOptOutRepository optOuts) {
        this.props = props;
        this.app = app;
        this.gateway = gateway;
        this.messages = messages;
        this.appointments = appointments;
        this.appointmentService = appointmentService;
        this.notifications = notifications;
        this.clock = clock;
        this.optOuts = optOuts;
    }

    @Transactional
    public void handle(JsonNode root) {
        if (root == null || !root.has("entry")) {
            return;
        }
        for (JsonNode entry : root.path("entry")) {
            if (!entry.has("changes")) {
                continue;
            }
            for (JsonNode change : entry.path("changes")) {
                JsonNode value = change.path("value");
                if (value.isMissingNode()) {
                    continue;
                }
                // statuses
                if (value.has("statuses")) {
                    for (JsonNode s : value.path("statuses")) {
                        try {
                            status(s);
                        } catch (RuntimeException e) {
                            log.warn("WhatsApp webhook öğesi işlenemedi: {}", e.getClass().getSimpleName());
                        }
                    }
                }
                // messages
                if (value.has("messages")) {
                    for (JsonNode m : value.path("messages")) {
                        try {
                            message(m);
                        } catch (RuntimeException e) {
                            log.warn("WhatsApp webhook öğesi işlenemedi: {}", e.getClass().getSimpleName());
                        }
                    }
                }
            }
        }
    }

    private void status(JsonNode s) {
        String id = s.path("id").asText("");
        if (id.isBlank()) {
            return;
        }
        String statusStr = s.path("status").asText("");
        String newStatus;
        switch (statusStr) {
            case "sent" -> newStatus = "SENT";
            case "delivered" -> newStatus = "DELIVERED";
            case "read" -> newStatus = "READ";
            case "failed" -> newStatus = "FAILED";
            default -> {
                return;
            }
        }

        Optional<CustomerMessage> opt = messages.findByWaMessageId(id);
        if (opt.isEmpty()) {
            return;
        }
        CustomerMessage msg = opt.get();
        String current = msg.getStatus();

        // Sıra: SENT(1) < DELIVERED(2) < READ(3); FAILED yalnız mevcut SENT ise yazılır
        int currentOrder = order(current);
        int newOrder = order(newStatus);

        boolean shouldUpdate = false;
        if ("FAILED".equals(newStatus)) {
            if ("SENT".equals(current)) {
                shouldUpdate = true;
            }
        } else {
            if (newOrder > currentOrder) {
                shouldUpdate = true;
            }
        }

        if (shouldUpdate) {
            msg.setStatus(newStatus);
            msg.setUpdatedAt(LocalDateTime.now(clock));
            if ("FAILED".equals(newStatus)) {
                String error = s.path("errors").path(0).path("title").asText("");
                if (error.length() > 300) {
                    error = error.substring(0, 300);
                }
                msg.setError(error);
            }
            messages.save(msg);
        }
    }

    private int order(String status) {
        return switch (status) {
            case "SENT" -> 1;
            case "DELIVERED" -> 2;
            case "READ" -> 3;
            case "FAILED" -> 4;
            default -> 0;
        };
    }

    private void message(JsonNode m) {
        String from = m.path("from").asText("");
        String phone;
        try {
            phone = PhoneUtil.normalize("+" + from);
        } catch (RuntimeException e) {
            return;
        }

        // payload: button.payload veya interactive.button_reply.id
        String payload = m.path("button").path("payload").asText("");
        if (payload.isBlank()) {
            payload = m.path("interactive").path("button_reply").path("id").asText("");
        }

        String text = m.path("text").path("body").asText("");

        if (ReplyPayload.OPT_OUT.equals(payload) || matches(text, STOP_WORDS)) {
            optOut(phone);
            return;
        }
        if (payload.isBlank() && matches(text, START_WORDS)) {
            optIn(phone);
            return;
        }
        if (payload.isBlank()) {
            return; // serbest yazılan mesajlara şu an cevap yok
        }

        Optional<ReplyPayload.Parsed> parsed = ReplyPayload.parse(props.appSecret(), payload);
        if (parsed.isEmpty()) {
            return;
        }

        ReplyPayload.Parsed p = parsed.get();
        Optional<Appointment> opt = appointments.findById(p.appointmentId());
        if (opt.isEmpty()) {
            return;
        }
        Appointment a = opt.get();

        // Gönderen doğrulama
        String customerPhone = a.getCustomerPhone();
        if (customerPhone == null || !customerPhone.equals(phone)) {
            log.warn("WhatsApp webhook: gönderen telefon eşleşmedi (appointmentId={}, from={}, expected={})",
                    a.getId(), phone, customerPhone);
            return;
        }

        // Tekrar kontrolü (eski mesaj kontrolünden ÖNCE): Meta aynı olayı yeniden gönderirse ilk seferde iptal edilen
        // randevu "değişmiş" sayılıp müşteriye ikinci, kafa karıştıran bir mesaj gitmesin.
        if (messages.existsByAppointmentIdAndTypeAndAppointmentStart(a.getId(), "REPLY", p.appointmentStart())) {
            return;
        }

        // Eski mesaj kontrolü
        if (a.getStatus() != AppointmentStatus.CONFIRMED
                || !a.getStartTime().equals(p.appointmentStart())) {
            String base = app.publicBaseUrl();
            if (base != null && base.endsWith("/")) {
                base = base.substring(0, base.length() - 1);
            }
            String url = base + "/r/" + a.getManageToken();
            reply(a, "Bu randevu değişmiş ya da iptal edilmiş. Güncel bilgi için: " + url);
            return;
        }

        // REPLY kaydı
        CustomerMessage replyMsg = new CustomerMessage();
        replyMsg.setBusinessId(a.getBusiness().getId());
        replyMsg.setAppointmentId(a.getId());
        replyMsg.setType("REPLY");
        replyMsg.setAppointmentStart(a.getStartTime());
        replyMsg.setStatus(p.action().name());
        LocalDateTime now = LocalDateTime.now(clock);
        replyMsg.setCreatedAt(now);
        replyMsg.setUpdatedAt(now);
        messages.save(replyMsg);

        // Cevabı randevuda sakla
        a.setCustomerReply(p.action().name());
        a.setCustomerReplyFor(a.getStartTime());

        // Eylem
        String firstName = firstNameOrDefault(a.getCustomerName());
        String businessName = a.getBusiness().getName();
        String timeStr = formatTime(a.getStartTime());

        switch (p.action()) {
            case GELIYORUM -> {
                notifications.changed(a);
                reply(a, "Teşekkürler " + firstName + ", " + businessName + " sizi " + timeStr + " bekliyor.");
            }
            case GELEMIYORUM, BASKA_GUN -> {
                boolean iptalEdilebilir = a.getStartTime().isAfter(LocalDateTime.now(clock).plusHours(app.cancelMinHours()));
                String base = app.publicBaseUrl();
                if (base != null && base.endsWith("/")) {
                    base = base.substring(0, base.length() - 1);
                }
                if (iptalEdilebilir) {
                    appointmentService.cancelByToken(a.getManageToken());
                    String prefix = (p.action() == ReplyPayload.Action.GELEMIYORUM)
                            ? "Randevunuz iptal edildi. Yeni randevu almak isterseniz: "
                            : "Randevunuz iptal edildi. Yeni saat seçmek için: ";
                    String url = base + RebookLink.path(a);
                    reply(a, prefix + url);
                } else {
                    notifications.customerCantCome(a);
                    String phoneNum = a.getBusiness().getPhoneNumber();
                    String contact = (phoneNum != null && !phoneNum.isBlank()) ? phoneNum : businessName;
                    reply(a, "Randevunuza " + app.cancelMinHours() + " saatten az kaldığı için otomatik iptal edemedik. "
                            + "İşletmeye haber verdik; lütfen onları arayın: " + contact);
                }
            }
        }
    }

    private static boolean matches(String text, Set<String> words) {
        if (text == null) {
            return false;
        }
        String t = text.trim().toLowerCase(Locale.forLanguageTag("tr-TR")).replaceAll("[.!?]+$", "").trim();
        return words.contains(t);
    }

    private void optOut(String phone) {
        if (optOuts.existsById(phone)) {
            return;
        }
        optOuts.save(new com.bunyaminbanazili.berberrandevusistemi.entity.WhatsAppOptOut(phone, LocalDateTime.now(clock)));
        replyTo(phone, "Tamam, bu numaraya artık randevu mesajı göndermeyeceğiz. Yeniden isterseniz BAŞLAT yazın.");
    }

    private void optIn(String phone) {
        if (!optOuts.existsById(phone)) {
            return;
        }
        optOuts.deleteById(phone);
        replyTo(phone, "Tamam, randevu mesajları yeniden açıldı.");
    }

    private void replyTo(String phone, String text) {
        gateway.sendText(phone, text);
    }

    private void reply(Appointment a, String text) {
        replyTo(a.getCustomerPhone(), text);
    }

    private String firstNameOrDefault(String customerName) {
        if (customerName == null || customerName.isBlank()) {
            return "değerli müşterimiz";
        }
        String trimmed = customerName.trim();
        int space = trimmed.indexOf(' ');
        return (space > 0) ? trimmed.substring(0, space) : trimmed;
    }

    private String formatTime(LocalDateTime start) {
        if (start == null) {
            return "";
        }
        LocalDateTime now = LocalDateTime.now(clock);
        DateTimeFormatter formatter;
        if (start.toLocalDate().equals(now.toLocalDate())) {
            formatter = DateTimeFormatter.ofPattern("HH:mm", Locale.forLanguageTag("tr-TR"));
        } else {
            formatter = DateTimeFormatter.ofPattern("d MMMM EEEE HH:mm", Locale.forLanguageTag("tr-TR"));
        }
        return start.format(formatter);
    }
}
