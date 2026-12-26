package com.bunyaminbanazili.berberrandevusistemi.billing;

import com.bunyaminbanazili.berberrandevusistemi.account.MailMessage;
import com.bunyaminbanazili.berberrandevusistemi.billing.iyzico.IyzicoClient;
import com.bunyaminbanazili.berberrandevusistemi.billing.iyzico.IyzicoException;
import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.BusinessPayment;
import com.bunyaminbanazili.berberrandevusistemi.entity.CardSubscription;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.enums.CardSubscriptionStatus;
import com.bunyaminbanazili.berberrandevusistemi.enums.StaffRole;
import com.bunyaminbanazili.berberrandevusistemi.notification.NotificationService;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessPaymentRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.CardSubscriptionRepository;
import com.bunyaminbanazili.berberrandevusistemi.service.AdminAuditService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.BiFunction;

/**
 * Kart aboneliğini iyzico ile eşitler: form sonucunu alır, ödemeleri işler, günlük çekimi başlatır,
 * iptal isteklerini iyzico'ya iletir. Ağ isteği asla işlem içinde yapılmaz; veritabanı adımları
 * kısa işlemlerde (TransactionTemplate) çalışır. Aynı kayıt iki kez işlense de sonuç değişmez.
 */
@Service
public class CardSubscriptionSync {

    private static final Logger log = LoggerFactory.getLogger(CardSubscriptionSync.class);

    /** Çekilemeyen ödemede ek açık gün (kullanıcı kararı 25 Ara). */
    public static final int GRACE_DAYS = 3;

    /** Daha erken çekim başlatılmaz: bankadan gece yarısı SMS gitmesin. */
    static final int CHARGE_FROM_HOUR = 10;

    private static final Locale TR = Locale.forLanguageTag("tr-TR");
    private static final DateTimeFormatter DAY_MONTH = DateTimeFormatter.ofPattern("d MMMM", TR);

    private final CardSubscriptionRepository cards;
    private final BusinessRepository businesses;
    private final BusinessPaymentRepository payments;
    private final IyzicoClient iyzico;
    private final NotificationService notifications;
    private final AdminAuditService audit;
    private final AppProperties props;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final TransactionTemplate tx;

    public CardSubscriptionSync(CardSubscriptionRepository cards, BusinessRepository businesses,
                                BusinessPaymentRepository payments, IyzicoClient iyzico,
                                NotificationService notifications, AdminAuditService audit,
                                AppProperties props, ApplicationEventPublisher events, Clock clock,
                                PlatformTransactionManager transactionManager) {
        this.cards = cards;
        this.businesses = businesses;
        this.payments = payments;
        this.iyzico = iyzico;
        this.notifications = notifications;
        this.audit = audit;
        this.props = props;
        this.events = events;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
    }

    /** Açık (iptal edilmemiş) tüm kart aboneliklerini eşitler. Biri hata verse de döngü sürer. */
    public void syncAll() {
        for (Long id : cards.findOpenIds()) {
            try {
                sync(id, false);
            } catch (IyzicoException e) {
                log.warn("Kart aboneliği eşitlenemedi: id={} mesaj={}", id, e.getMessage());
            } catch (RuntimeException e) {
                log.error("Kart aboneliği eşitlenirken hata: id={}", id, e);
            }
        }
    }

    /**
     * Tek bir kart aboneliğini iyzico ile eşitler.
     *
     * @param now true ise sırası ve saati beklenmez (kart sayfasından dönüş, iyzico bildirimi)
     */
    public void sync(Long id, boolean now) {
        CardSubscription c = cards.findById(id).orElse(null);
        if (c == null || c.getStatus() == CardSubscriptionStatus.CANCELED) return;

        if (c.getStatus() == CardSubscriptionStatus.FORM) {
            c = adopt(c);
            if (c == null) return;
            now = true;
        }

        if (c.getCancelRequestedAt() != null) {
            cancelAtIyzico(c);
            return;
        }

        if (c.getStatus() == CardSubscriptionStatus.SCHEDULED && !startDue(c)) return;

        if (c.getStatus() == CardSubscriptionStatus.ACTIVE && !now
                && c.getPaidUntil() != null && c.getPaidUntil().isAfter(today())) {
            return;
        }

        c = apply(c, iyzico.get(c.getSubscriptionRef()));

        if (c.getStatus() == CardSubscriptionStatus.ACTIVE) {
            if (c.getPaidUntil() != null && graceOver(c)) {
                log.error("Kart ödemesinin sonucu gelmedi: id={}", id);
            }
            return;
        }
        if (c.getStatus() == CardSubscriptionStatus.CANCELED) return;

        if (graceOver(c)) {
            LocalDateTime nowTime = LocalDateTime.now(clock);
            locked(c, (b, cur) -> {
                cards.requestCancel(List.of(id), nowTime);
                if (b != null) audit.log("iyzico", b, "KART_DURDU", "ödeme alınamadı");
                return null;
            });
            cancelAtIyzico(c);
            return;
        }

        if ((now || LocalDateTime.now(clock).getHour() >= CHARGE_FROM_HOUR) && tryClaim(id)) {
            try {
                if (c.getFailedOrderRef() == null) {
                    iyzico.activate(c.getSubscriptionRef());
                } else {
                    iyzico.retry(c.getFailedOrderRef());
                }
            } catch (IyzicoException e) {
                if (e.uncertain()) throw e;
                log.info("Kart çekimi başlatılamadı: id={} errorCode={}", id, e.errorCode());
                locked(c, (b, cur) -> {
                    pastDue(b, cur);
                    return null;
                });
                return;
            }
            apply(c, iyzico.get(c.getSubscriptionRef()));
        }
    }

    /** Tek işlemde önce işletmeyi kilitler, sonra kaydı yeniden okur ve işi çalıştırır. */
    private <T> T locked(CardSubscription c, BiFunction<Business, CardSubscription, T> work) {
        return tx.execute(status -> {
            Business b = null;
            if (c.getBusinessId() != null) {
                b = businesses.findByIdForUpdate(c.getBusinessId()).orElse(null);
            }
            CardSubscription fresh = cards.findById(c.getId()).orElse(c);
            return work.apply(b, fresh);
        });
    }

    /** Abonelik bitişini en az d yapar; asla geri çekmez. */
    private static void extendTo(Business b, LocalDate d) {
        if (b.getSubscriptionEndsAt() == null || b.getSubscriptionEndsAt().isBefore(d)) {
            b.setSubscriptionEndsAt(d);
        }
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    /** Ödeme alınamadıysa ek süre doldu mu? Hiç ödenmemişse de dolmuş sayılır. */
    private boolean graceOver(CardSubscription c) {
        if (c.getPaidUntil() == null) return true;
        return today().isAfter(c.getPaidUntil().plusDays(GRACE_DAYS));
    }

    /** Günde bir çekim denemesi hakkı; 1 dönerse hak alındı. */
    private boolean tryClaim(Long id) {
        Integer updated = tx.execute(status -> cards.claimAttempt(id, today()));
        return updated != null && updated == 1;
    }

    /** Kart formu sonucunu alır; form henüz doldurulmadıysa null döner. */
    private CardSubscription adopt(CardSubscription c) {
        IyzicoClient.SubscriptionRef r;
        try {
            r = iyzico.checkoutResult(c.getFormToken());
        } catch (IyzicoException e) {
            if (e.uncertain() || e.httpStatus() == 401 || e.httpStatus() == 403 || e.httpStatus() == 429) {
                throw e;
            }
            // Form doldurulmamış: 24 saatten eskiyse kaydı kapat.
            if (c.getCreatedAt() != null && c.getCreatedAt().isBefore(LocalDateTime.now(clock).minusHours(24))) {
                locked(c, (b, cur) -> {
                    if (cur.getStatus() == CardSubscriptionStatus.FORM) {
                        cur.setStatus(CardSubscriptionStatus.CANCELED);
                    }
                    return null;
                });
            }
            return null;
        }
        if (r.referenceCode() == null || r.referenceCode().isBlank()) return null;

        return locked(c, (b, cur) -> {
            if (cur.getStatus() != CardSubscriptionStatus.FORM) return cur;
            cur.setSubscriptionRef(r.referenceCode());
            cur.setCustomerRef(r.customerReferenceCode());
            cur.setStatus("PENDING".equals(r.status())
                    ? CardSubscriptionStatus.SCHEDULED : CardSubscriptionStatus.ACTIVE);
            boolean duplicate = b == null || hasOtherRunning(cur);
            if (duplicate) {
                cur.setCancelRequestedAt(LocalDateTime.now(clock));
                log.error("Fazladan kart aboneliği iptal ediliyor, çekim olduysa elle iade: id={}", cur.getId());
                // abonelik no, işletme silinse de iyzico panelinde çekimi bulmak için
                audit.log("iyzico", b, AdminAuditService.CARD_DUPLICATE, label(cur) + ", iyzico abonelik no " + cur.getSubscriptionRef() + (b == null ? ", işletme silinmiş" : ""));
            } else {
                audit.log("iyzico", b, "KART_BAGLANDI", label(cur));
            }
            return cur;
        });
    }

    /** Aynı işletmenin bu kayıttan başka yürüyen kart aboneliği var mı? */
    private boolean hasOtherRunning(CardSubscription self) {
        if (self.getBusinessId() == null) return false;
        return cards.findByBusinessIdOrderByIdDesc(self.getBusinessId()).stream()
                .anyMatch(x -> !x.getId().equals(self.getId()) && x.isRunning());
    }

    /** SCHEDULED abonelik başlatılmaya hazır mı? Ücretsiz/ödenmiş süre bittiyse başlatır. */
    private boolean startDue(CardSubscription c) {
        return Boolean.TRUE.equals(locked(c, (b, cur) -> {
            if (cur.getPaidUntil() != null) return true;
            if (b == null) return false;
            LocalDate today = today();
            if (b.getSubscriptionEndsAt() != null && !b.getSubscriptionEndsAt().isBefore(today)) return false;
            LocalDate yesterday = today.minusDays(1);
            cur.setPaidUntil(yesterday);
            extendTo(b, yesterday.plusDays(GRACE_DAYS));
            return true;
        }));
    }

    /** iyzico abonelik durumunu ve dönemlerini veritabanına işler. */
    private CardSubscription apply(CardSubscription c0, IyzicoClient.Subscription s) {
        return locked(c0, (b, c) -> {
            LocalDate today = today();
            BigDecimal paid = null;
            LocalDate latestEnd = null;
            IyzicoClient.Order latest = null;

            List<IyzicoClient.Order> orders = s.orders() == null ? List.of() : s.orders().stream()
                    .sorted(Comparator.comparing(IyzicoClient.Order::startPeriod,
                                    Comparator.nullsFirst(Comparator.naturalOrder()))
                            .thenComparing(o -> "SUCCESS".equals(o.status())))
                    .toList();

            for (IyzicoClient.Order o : orders) {
                if ("SUCCESS".equals(o.status()) || "FAILED".equals(o.status())) latest = o;
                if (!"SUCCESS".equals(o.status())) continue;
                if (o.referenceCode() == null || payments.existsByExternalRef(o.referenceCode())) continue;
                if (b == null) {
                    log.error("Silinmiş işletmenin kartından ödeme alındı, elle iade gerekir: dönem={}", o.referenceCode());
                    continue;
                }
                BusinessPayment p = new BusinessPayment();
                p.setBusinessId(b.getId());
                p.setBusinessName(b.getName());
                p.setAmount(o.price() == null ? BigDecimal.ZERO : o.price());
                p.setPaidOn(today);
                p.setMethod("KART");
                p.setNote("Kart aboneliği: " + label(c));
                p.setCreatedBy("iyzico");
                p.setCreatedAt(LocalDateTime.now(clock));
                p.setExternalRef(o.referenceCode());
                payments.save(p);
                paid = paid == null ? p.getAmount() : paid.add(p.getAmount());

                LocalDate end = o.endPeriod() == null ? c.getPeriod().addTo(today)
                        : o.endPeriod().atZone(clock.getZone()).toLocalDate();
                if (latestEnd == null || end.isAfter(latestEnd)) latestEnd = end;
            }

            if (latestEnd != null && (c.getPaidUntil() == null || latestEnd.isAfter(c.getPaidUntil()))) {
                c.setPaidUntil(latestEnd);
            }

            if (paid != null && b != null) {
                extendTo(b, c.getPaidUntil());
                b.setTrial(false);
                b.setPlan(c.getPlan());
                audit.log("iyzico", b, "KART_ODEMESI", paid + " TL " + label(c) + ", son gün " + c.getPaidUntil());
            }

            if (c.getStatus() == CardSubscriptionStatus.CANCELED) return c;

            String st = s.status() == null ? "" : s.status();
            switch (st) {
                case "CANCELED", "EXPIRED", "UPGRADED" -> {
                    c.setStatus(CardSubscriptionStatus.CANCELED);
                    if (c.getCancelRequestedAt() == null) {
                        log.warn("Kart aboneliği iyzico tarafında kapanmış: id={}", c.getId());
                    }
                }
                case "ACTIVE", "UNPAID" -> {
                    if (latest != null && "FAILED".equals(latest.status())
                            && (latest.referenceCode() == null || !payments.existsByExternalRef(latest.referenceCode()))) {
                        c.setFailedOrderRef(latest.referenceCode());
                        pastDue(b, c);
                    } else {
                        c.setStatus(CardSubscriptionStatus.ACTIVE);
                        c.setPastDueSince(null);
                        c.setFailedOrderRef(null);
                    }
                }
                default -> {
                    // durum değişmez (PENDING ya da tanınmayan durum)
                }
            }

            // Ek günler yalnız süren aboneliğe; iptal eden, ödediği günün sonunda kapanır.
            if (b != null && c.isRunning() && c.getStatus() != CardSubscriptionStatus.SCHEDULED
                    && c.getPaidUntil() != null && !c.getPaidUntil().isAfter(today)) {
                extendTo(b, c.getPaidUntil().plusDays(GRACE_DAYS));
            }

            return c;
        });
    }

    /** Ödeme notu ve işlem kaydı için "Pro aylık" gibi. */
    static String label(CardSubscription c) {
        return planName(c) + " " + periodName(c);
    }

    private static String planName(CardSubscription c) {
        return c.getPlan() == null ? "" : switch (c.getPlan()) {
            case BASLANGIC -> "Başlangıç";
            case PRO -> "Pro";
        };
    }

    private static String periodName(CardSubscription c) {
        return c.getPeriod() == null ? "" : switch (c.getPeriod()) {
            case AYLIK -> "aylık";
            case YILLIK -> "yıllık";
        };
    }

    /** Çekim başarısız: durumu PAST_DUE yapar, ilk seferde sahibe haber verir. İptal isteyene haber gitmez. */
    private void pastDue(Business b, CardSubscription c) {
        if (c.getStatus() == CardSubscriptionStatus.PAST_DUE || c.getCancelRequestedAt() != null) return;
        c.setStatus(CardSubscriptionStatus.PAST_DUE);
        c.setPastDueSince(today());
        c.setLastAttemptOn(today());
        if (b == null || c.getPaidUntil() == null) return;
        LocalDate lastOpenDay = c.getPaidUntil().plusDays(GRACE_DAYS);
        notifications.cardPaymentFailed(b, lastOpenDay);
        Staff owner = b.getStaff().stream()
                .filter(x -> x.getRole() == StaffRole.OWNER)
                .findFirst().orElse(null);
        if (owner == null || owner.getEmail() == null || owner.getEmail().isBlank()) return;
        String body = "Merhaba " + owner.getFullName() + ",\n\n"
                + b.getName() + " aboneliğinizin ücreti kayıtlı kartınızdan çekilemedi. "
                + "Kartınızın limitini ve son kullanma tarihini kontrol edin; her gün yeniden deneyeceğiz.\n\n"
                + "Kartınızı değiştirmek için: " + props.publicBaseUrl() + "/abonelik\n\n"
                + lastOpenDay.format(DAY_MONTH) + " gününe kadar ödeme alınamazsa yeni randevu alma kapanır. "
                + "Kayıtlarınız silinmez.\n\nHadiBakıma";
        events.publishEvent(new MailMessage(owner.getEmail(), "Kartınızdan ödeme alınamadı", body));
    }

    /** iyzico'da aboneliği iptal eder; belirsiz hata yükseltilir, kesin hata yutulur. */
    private void cancelAtIyzico(CardSubscription c) {
        try {
            iyzico.cancel(c.getSubscriptionRef());
        } catch (IyzicoException e) {
            if (e.uncertain()) throw e;
            log.warn("Kart aboneliği iptal edilemedi: id={} errorCode={}", c.getId(), e.errorCode());
        }
        CardSubscription after = apply(c, iyzico.get(c.getSubscriptionRef()));
        if (after.getStatus() != CardSubscriptionStatus.CANCELED) {
            log.error("Kart aboneliği iyzico'da hâlâ açık, iptal yeniden denenecek: id={}", c.getId());
        }
    }
}
