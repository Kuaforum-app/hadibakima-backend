package com.bunyaminbanazili.berberrandevusistemi.billing;

import com.bunyaminbanazili.berberrandevusistemi.account.MailMessage;
import com.bunyaminbanazili.berberrandevusistemi.billing.iyzico.IyzicoClient;
import com.bunyaminbanazili.berberrandevusistemi.billing.iyzico.IyzicoException;
import com.bunyaminbanazili.berberrandevusistemi.billing.iyzico.IyzicoProperties;
import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.CardSubscription;
import com.bunyaminbanazili.berberrandevusistemi.entity.CustomerMessage;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.enums.CardSubscriptionStatus;
import com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException;
import com.bunyaminbanazili.berberrandevusistemi.notification.whatsapp.WhatsAppGateway;
import com.bunyaminbanazili.berberrandevusistemi.notification.whatsapp.WhatsAppProperties;
import com.bunyaminbanazili.berberrandevusistemi.notification.whatsapp.WhatsAppTemplate;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.CardSubscriptionRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.CustomerMessageRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.WhatsAppOptOutRepository;
import com.bunyaminbanazili.berberrandevusistemi.util.PhoneUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Kart aboneliği yenileme haberi: işletme sahibine önce WhatsApp, olmazsa e-posta gönderir.
 * Kayıt mevcut customer_messages tablosundadır; appointmentId null, appointmentStart paket bitiş günüdür.
 *
 * Meta şablon metni:
 * "Merhaba {{1}}, HadiBakıma aboneliğiniz {{2}} yenileniyor.
 * İşletme: {{3}}
 * Paket: {{4}}
 * Tutar: {{5}}
 * Ücret kayıtlı kartınızdan çekilecek."
 *
 * Ücretsiz ay ilk çekim şablonu:
 * "Merhaba {{1}}, HadiBakıma ücretsiz süreniz {{2}} bitiyor.
 * İşletme: {{3}}
 * Paket: {{4}}
 * Tutar: {{5}}
 * İlk ücret {{6}} tarihinde kayıtlı kartınızdan çekilecek."
 *
 * Paket fark etmez, Başlangıç da alır. Bu işletme sahibine giden abonelik bilgilendirmesidir; müşteri randevu
 * WhatsApp'ı değildir, bu yüzden plan.isWhatsappAllowed kısıtına bakılmaz.
 */
@Component
public class RenewalNotice {

    private static final Logger log = LoggerFactory.getLogger(RenewalNotice.class);

    public static final String TEMPLATE = "abonelik_yenileme";
    public static final String FIRST_CHARGE_TEMPLATE = "abonelik_ilk_cekim";
    public static final List<String> TYPES = List.of("RENEWAL_7", "RENEWAL_1");

    private static final Locale TR = Locale.forLanguageTag("tr-TR");
    private static final DateTimeFormatter DAY_MONTH = DateTimeFormatter.ofPattern("d MMMM", TR);

    private final CustomerMessageRepository messages;
    private final BusinessRepository businesses;
    private final CardSubscriptionRepository cards;
    private final IyzicoClient iyzico;
    private final IyzicoProperties iyzicoProps;
    private final WhatsAppGateway gateway;
    private final WhatsAppProperties whatsappProps;
    private final WhatsAppOptOutRepository optOuts;
    private final AppProperties props;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final TransactionTemplate tx;

    public RenewalNotice(CustomerMessageRepository messages, BusinessRepository businesses,
                         CardSubscriptionRepository cards, IyzicoClient iyzico,
                         IyzicoProperties iyzicoProps, WhatsAppGateway gateway,
                         WhatsAppProperties whatsappProps, WhatsAppOptOutRepository optOuts,
                         AppProperties props, ApplicationEventPublisher events, Clock clock,
                         PlatformTransactionManager transactionManager) {
        this.messages = messages;
        this.businesses = businesses;
        this.cards = cards;
        this.iyzico = iyzico;
        this.iyzicoProps = iyzicoProps;
        this.gateway = gateway;
        this.whatsappProps = whatsappProps;
        this.optOuts = optOuts;
        this.props = props;
        this.events = events;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
    }

    @Async
    @Scheduled(cron = "0 5/10 10-20 * * *", zone = "Europe/Istanbul")
    public void tick() {
        if (!props.requestJobsEnabled() || !iyzicoProps.active()) return;
        run();
    }

    public void run() {
        LocalDate today = LocalDate.now(clock);
        List<Long> ids = messages.findNoticeIds(TYPES, List.of("PENDING", "FAILED"),
                today.minusDays(1).atStartOfDay());
        for (Long id : ids) {
            try {
                process(id);
            } catch (IyzicoException e) {
                log.warn("Yenileme haberi için tutar alınamadı, yeniden denenecek: id={} mesaj={}", id, e.getMessage());
            } catch (RuntimeException e) {
                log.error("Yenileme haberi işlenemedi: id={}", id, e);
            }
        }
    }

    public void process(Long id) {
        LocalDate today = LocalDate.now(clock);
        Notice n = tx.execute(status -> {
            CustomerMessage m = messages.findById(id).orElse(null);
            if (m == null || !("PENDING".equals(m.getStatus()) || "FAILED".equals(m.getStatus()))) {
                return null;
            }

            Business b = businesses.findById(m.getBusinessId()).orElse(null);
            Staff owner = b == null ? null : b.getStaff().stream()
                    .filter(Staff::isOwner)
                    .findFirst()
                    .orElse(null);
            CardSubscription card = b == null ? null : cards.findByBusinessIdOrderByIdDesc(b.getId()).stream()
                    .filter(CardSubscription::willRenew)
                    .findFirst()
                    .orElse(null);

            String reason = null;
            if (b == null || !b.isActive()) {
                reason = "işletme aktif değil";
            } else if (owner == null) {
                reason = "sahip yok";
            } else if (card == null) {
                reason = "kart yok";
            } else if (card.getSubscriptionRef() == null || card.getSubscriptionRef().isBlank()) {
                reason = "abonelik referansı yok";
            } else if (m.getAppointmentStart() == null) {
                reason = "bitiş günü yok";
            }

            LocalDate endsAt = m.getAppointmentStart() == null ? null : m.getAppointmentStart().toLocalDate();
            long days = endsAt == null ? 0 : ChronoUnit.DAYS.between(today, endsAt);
            if (reason == null && (days < 1 || !endsAt.equals(b.getSubscriptionEndsAt()))) {
                reason = "bitiş günü uygun değil";
            }

            if (reason == null) {
                CardSubscriptionStatus st = card.getStatus();
                if (st == CardSubscriptionStatus.ACTIVE) {
                    if (!endsAt.equals(card.getPaidUntil())) {
                        reason = "kart bitişi uyuşmuyor";
                    }
                } else if (st == CardSubscriptionStatus.SCHEDULED) {
                    if (card.getPaidUntil() != null) {
                        reason = "kart bitişi uyuşmuyor";
                    }
                } else {
                    reason = "kart durumu uygun değil";
                }
            }

            if (reason != null) {
                m.setStatus("SKIPPED");
                m.setError(reason);
                m.setUpdatedAt(LocalDateTime.now(clock));
                messages.save(m);
                return null;
            }

            String cardStatus = card.getStatus() == CardSubscriptionStatus.ACTIVE ? "ACTIVE" : "SCHEDULED";
            String planLabel = CardSubscriptionSync.planName(card) + ", " + CardSubscriptionSync.periodName(card);
            return new Notice(id, m.getStatus(), b.getName(), owner.getFullName(), owner.getEmail(),
                    owner.getPhoneNumber(), cardStatus, card.getSubscriptionRef(), planLabel,
                    b.isTrial(), endsAt, days);
        });
        if (n == null) return;

        IyzicoClient.Subscription sub = iyzico.get(n.subscriptionRef());
        String expected = "ACTIVE".equals(n.cardStatus()) ? "ACTIVE" : "PENDING";
        if (!expected.equals(sub.status())) {
            skip(id, "iyzico durumu uyuşmuyor");
            return;
        }
        BigDecimal price = iyzico.planPrice(sub.pricingPlanReferenceCode());

        String from = n.status();
        String date = n.endsAt().plusDays(1).format(DAY_MONTH);
        if ("PENDING".equals(n.status()) && ("ACTIVE".equals(n.cardStatus()) || n.trial()) && whatsappProps.active()) {
            String phone = null;
            try {
                phone = PhoneUtil.normalize(n.ownerPhone());
            } catch (BadRequestException e) {
                phone = null;
            }
            if (phone != null && !optOuts.existsById(phone)) {
                int claimed = messages.claim(id, "PENDING", "SENDING", LocalDateTime.now(clock));
                if (claimed != 1) return;

                boolean isActive = "ACTIVE".equals(n.cardStatus());
                String templateName = isActive ? TEMPLATE : FIRST_CHARGE_TEMPLATE;
                List<String> params = isActive
                        ? List.of(clean(firstName(n.ownerName())), when(n.days()), clean(n.businessName()),
                                clean(n.planLabel()), amount(price))
                        : List.of(clean(firstName(n.ownerName())), when(n.days()), clean(n.businessName()),
                                clean(n.planLabel()), amount(price), date);
                WhatsAppTemplate t = new WhatsAppTemplate(
                        phone,
                        templateName,
                        params,
                        List.of(),
                        null);

                Optional<String> result;
                try {
                    result = gateway.send(t);
                } catch (RuntimeException e) {
                    log.warn("WhatsApp gönderimi başarısız: {}", e.getClass().getSimpleName());
                    result = Optional.empty();
                }

                if (result.isPresent()) {
                    String waId = result.get();
                    tx.execute(status -> {
                        CustomerMessage m = messages.findById(id).orElse(null);
                        if (m != null) {
                            m.setStatus("SENT");
                            m.setWaMessageId(waId);
                            m.setUpdatedAt(LocalDateTime.now(clock));
                            messages.save(m);
                        }
                        return null;
                    });
                    return;
                }

                tx.execute(status -> {
                    CustomerMessage m = messages.findById(id).orElse(null);
                    if (m != null) {
                        m.setStatus("FAILED");
                        m.setError("gönderilemedi");
                        m.setUpdatedAt(LocalDateTime.now(clock));
                        messages.save(m);
                    }
                    return null;
                });
                from = "FAILED";
            }
        }

        if (n.ownerEmail() == null || n.ownerEmail().isBlank()) {
            skip(id, "e-posta yok");
            return;
        }

        String ad = firstName(n.ownerName());
        String whenText = when(n.days());
        String amountText = amount(price);
        String subject;
        String body;
        if ("ACTIVE".equals(n.cardStatus())) {
            subject = "Aboneliğiniz " + whenText + " yenileniyor";
            body = "Merhaba " + ad + ",\n\n"
                    + "HadiBakıma aboneliğiniz " + whenText + " yenileniyor.\n\n"
                    + "İşletme: " + clean(n.businessName()) + "\n"
                    + "Paket: " + clean(n.planLabel()) + "\n"
                    + "Tutar: " + amountText + "\n\n"
                    + "Ücret kayıtlı kartınızdan çekilecek.\n\n"
                    + "HadiBakıma";
        } else if (n.trial()) {
            subject = "Ücretsiz süreniz " + whenText + " bitiyor";
            body = "Merhaba " + ad + ",\n\n"
                    + "HadiBakıma ücretsiz süreniz " + whenText + " bitiyor.\n\n"
                    + "İşletme: " + clean(n.businessName()) + "\n"
                    + "Paket: " + clean(n.planLabel()) + "\n"
                    + "Tutar: " + amountText + "\n\n"
                    + "İlk ücret " + date + " tarihinde kayıtlı kartınızdan çekilecek.\n\n"
                    + "HadiBakıma";
        } else {
            subject = "Abonelik süreniz " + whenText + " bitiyor";
            body = "Merhaba " + ad + ",\n\n"
                    + "HadiBakıma abonelik süreniz " + whenText + " bitiyor.\n\n"
                    + "İşletme: " + clean(n.businessName()) + "\n"
                    + "Paket: " + clean(n.planLabel()) + "\n"
                    + "Tutar: " + amountText + "\n\n"
                    + "Ücret " + date + " tarihinde kayıtlı kartınızdan çekilecek.\n\n"
                    + "HadiBakıma";
        }

        String finalFrom = from;
        tx.execute(status -> {
            int claimed = messages.claim(id, finalFrom, "MAILED", LocalDateTime.now(clock));
            if (claimed == 1) {
                events.publishEvent(new MailMessage(n.ownerEmail(), subject, body));
            }
            return claimed;
        });
    }

    private void skip(Long id, String reason) {
        tx.execute(status -> {
            CustomerMessage m = messages.findById(id).orElse(null);
            if (m != null && ("PENDING".equals(m.getStatus()) || "FAILED".equals(m.getStatus()))) {
                m.setStatus("SKIPPED");
                m.setError(reason);
                m.setUpdatedAt(LocalDateTime.now(clock));
                messages.save(m);
            }
            return null;
        });
    }

    static String when(long days) {
        return days == 1 ? "yarın" : days + " gün sonra";
    }

    static String amount(BigDecimal value) {
        BigDecimal v = value == null ? BigDecimal.ZERO : value;
        boolean hasKurus = v.stripTrailingZeros().scale() > 0;
        DecimalFormatSymbols symbols = DecimalFormatSymbols.getInstance(TR);
        symbols.setGroupingSeparator('.');
        symbols.setDecimalSeparator(',');
        DecimalFormat format = new DecimalFormat(hasKurus ? "#,##0.00" : "#,##0", symbols);
        return format.format(v) + " ₺";
    }

    private static String firstName(String fullName) {
        if (fullName == null || fullName.isBlank()) return "değerli üyemiz";
        String first = fullName.trim().split("\\s+")[0];
        return clean(first);
    }

    private static String clean(String s) {
        return s == null ? "" : s.replaceAll("\\s+", " ").trim();
    }

    private record Notice(Long id, String status, String businessName, String ownerName,
                          String ownerEmail, String ownerPhone, String cardStatus,
                          String subscriptionRef, String planLabel, boolean trial,
                          LocalDate endsAt, long days) {
    }
}
