package com.bunyaminbanazili.berberrandevusistemi.notification.whatsapp;

import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.entity.CustomerMessage;
import com.bunyaminbanazili.berberrandevusistemi.entity.SaloonService;
import com.bunyaminbanazili.berberrandevusistemi.repository.CustomerMessageRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.WhatsAppOptOutRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Müşteriye tek WhatsApp şablon mesajı gönderir ve customer_messages tablosuna kaydeder.
 *
 * Meta onayına gidecek şablon metinleri:
 * <ul>
 *   <li>randevu_onay (20 Ara, etiketli, "siz"): "Merhaba {{1}}, randevunuz onaylandı.
İşletme: {{2}}
Zaman: {{3}}
Hizmet: {{4}}
Randevunuzu görmek ya da iptal etmek için aşağıdaki düğmeye dokunun." Düğmeler: [Bildirim istemiyorum] (hızlı cevap) + [Randevuyu gör] (URL)</li>
 *   <li>randevu_hatirlatma (20 Ara): "Merhaba {{1}}, randevunuz yaklaşıyor.
İşletme: {{2}}
Zaman: {{3}}
Gelebilecek misiniz?" Düğmeler: Geliyorum, Gelemiyorum, Başka güne al, Bildirim istemiyorum</li>
 * </ul>
 */
@Service
public class CustomerMessageSender {

    public static final String TEMPLATE_CONFIRMATION = "randevu_onay";
    public static final String TEMPLATE_REMINDER = "randevu_hatirlatma";

    private static final Locale TR = Locale.forLanguageTag("tr-TR");
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm", TR);
    private static final DateTimeFormatter FULL_FORMAT = DateTimeFormatter.ofPattern("d MMMM EEEE HH:mm", TR);

    private final WhatsAppGateway gateway;
    private final WhatsAppProperties props;
    private final CustomerMessageRepository messages;
    private final Clock clock;
    private final WhatsAppOptOutRepository optOuts;

    public CustomerMessageSender(WhatsAppGateway gateway, WhatsAppProperties props,
                                 CustomerMessageRepository messages, Clock clock,
                                 WhatsAppOptOutRepository optOuts) {
        this.gateway = gateway;
        this.props = props;
        this.messages = messages;
        this.clock = clock;
        this.optOuts = optOuts;
    }

    /**
     * Bu randevunun müşteri hatırlatmasını otomatik WhatsApp üstleniyor mu: hat açık ve anahtar dolu, telefon var,
     * gönderimi engelleyen bir sebep yok (paket, işletme ayarı, müşteri isteği) ve bu saat için başarısız gönderim yok.
     * true ise personele "müşteriye hatırlat" bildirimi gitmez; false ise eski yol (personel bildirimi) çalışır.
     */
    public boolean handlesReminder(Appointment a) {
        if (!props.active() || props.appSecret() == null || props.appSecret().isBlank()) return false;
        if (a.getCustomerPhone() == null || a.getCustomerPhone().isBlank()) return false;
        if (skipReason(a) != null) return false;
        return !messages.existsByAppointmentIdAndAppointmentStartAndStatus(a.getId(), a.getStartTime(), "FAILED");
    }

    /** Tek mesaj gönderir ve kaydeder; döndürdüğü değer kaydın durumu (SENT, FAILED, SKIPPED). */
    @Transactional
    public String send(Appointment a, String type) {
        LocalDateTime now = LocalDateTime.now(clock);
        CustomerMessage m = new CustomerMessage();
        m.setBusinessId(a.getBusiness().getId());
        m.setAppointmentId(a.getId());
        m.setType(type);
        m.setAppointmentStart(a.getStartTime());
        m.setCreatedAt(now);
        m.setUpdatedAt(now);

        String skip = skipReason(a);
        if (skip != null) {
            m.setStatus("SKIPPED");
            m.setError(skip);
            messages.save(m);
            return "SKIPPED";
        }

        if (!props.active()) {
            m.setStatus("SKIPPED");
            messages.save(m);
            return "SKIPPED";
        }

        WhatsAppTemplate t;
        if ("CONFIRMATION".equals(type)) {
            t = new WhatsAppTemplate(
                    a.getCustomerPhone(),
                    TEMPLATE_CONFIRMATION,
                    List.of(firstName(a), a.getBusiness().getName(), when(a.getStartTime(), now), services(a)),
                    List.of(ReplyPayload.OPT_OUT),
                    a.getManageToken());
        } else {
            List<String> payloads;
            try {
                payloads = List.of(
                        ReplyPayload.create(props.appSecret(), a.getId(), ReplyPayload.Action.GELIYORUM, a.getStartTime()),
                        ReplyPayload.create(props.appSecret(), a.getId(), ReplyPayload.Action.GELEMIYORUM, a.getStartTime()),
                        ReplyPayload.create(props.appSecret(), a.getId(), ReplyPayload.Action.BASKA_GUN, a.getStartTime()),
                        ReplyPayload.OPT_OUT);
            } catch (IllegalStateException e) {
                m.setStatus("FAILED");
                m.setError("WHATSAPP_APP_SECRET bos");
                messages.save(m);
                return "FAILED";
            }
            t = new WhatsAppTemplate(
                    a.getCustomerPhone(),
                    TEMPLATE_REMINDER,
                    List.of(firstName(a), a.getBusiness().getName(), when(a.getStartTime(), now)),
                    payloads,
                    null);
        }

        Optional<String> id = gateway.send(t);
        if (id.isPresent()) {
            m.setStatus("SENT");
            m.setWaMessageId(id.get());
        } else {
            m.setStatus("FAILED");
            m.setError("gönderilemedi");
        }
        messages.save(m);
        return m.getStatus();
    }

    private String skipReason(Appointment a) {
        if (!a.getBusiness().getPlan().isWhatsappAllowed()) {
            return "paket otomatik WhatsApp içermiyor";
        }
        if (!a.getBusiness().isWhatsappEnabled()) {
            return "işletme WhatsApp mesajlarını kapattı";
        }
        if (a.isWhatsappOptOut()) {
            return "müşteri randevuda istemedi";
        }
        if (optOuts.existsById(a.getCustomerPhone())) {
            return "numara mesaj istemiyor";
        }
        return null;
    }

    static String firstName(Appointment a) {
        String name = a.getCustomerName();
        if (name == null || name.isBlank()) {
            return "değerli müşterimiz";
        }
        String trimmed = name.trim();
        int space = trimmed.indexOf(' ');
        return space > 0 ? trimmed.substring(0, space) : trimmed;
    }

    static String when(LocalDateTime t, LocalDateTime now) {
        LocalDate date = t.toLocalDate();
        LocalDate today = now.toLocalDate();
        if (date.equals(today)) {
            return "bugün " + t.format(TIME_FORMAT);
        }
        if (date.equals(today.plusDays(1))) {
            return "yarın " + t.format(TIME_FORMAT);
        }
        return t.format(FULL_FORMAT);
    }

    static String services(Appointment a) {
        if (a.getServices() == null || a.getServices().isEmpty()) {
            return "randevu";
        }
        String joined = a.getServices().stream()
                .map(SaloonService::getName)
                .filter(n -> n != null && !n.isBlank())
                .collect(Collectors.joining(", "));
        return joined.isEmpty() ? "randevu" : joined;
    }
}
