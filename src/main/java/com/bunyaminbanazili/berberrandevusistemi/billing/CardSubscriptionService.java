package com.bunyaminbanazili.berberrandevusistemi.billing;

import com.bunyaminbanazili.berberrandevusistemi.billing.iyzico.IyzicoClient;
import com.bunyaminbanazili.berberrandevusistemi.billing.iyzico.IyzicoException;
import com.bunyaminbanazili.berberrandevusistemi.billing.iyzico.IyzicoPlans;
import com.bunyaminbanazili.berberrandevusistemi.billing.iyzico.IyzicoProperties;
import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.CardSubscription;
import com.bunyaminbanazili.berberrandevusistemi.entity.InvoiceProfile;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.enums.CardSubscriptionStatus;
import com.bunyaminbanazili.berberrandevusistemi.enums.InvoiceType;
import com.bunyaminbanazili.berberrandevusistemi.enums.SubscriptionPlan;
import com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException;
import com.bunyaminbanazili.berberrandevusistemi.exception.ConflictException;
import com.bunyaminbanazili.berberrandevusistemi.exception.ResourceNotFoundException;
import com.bunyaminbanazili.berberrandevusistemi.repository.CardSubscriptionRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.InvoiceProfileRepository;
import com.bunyaminbanazili.berberrandevusistemi.request.CardCheckoutRequest;
import com.bunyaminbanazili.berberrandevusistemi.response.AdminCardResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.CardCheckoutResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.CardSubscriptionResponse;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import com.bunyaminbanazili.berberrandevusistemi.service.AdminAuditService;
import com.bunyaminbanazili.berberrandevusistemi.service.PanelAccess;
import com.bunyaminbanazili.berberrandevusistemi.util.PhoneUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Kart aboneliği sahip uçları: durum, form açma, kart değiştirme, iptal ve iyzico dönüşü.
 * Ağ isteği asla işlem içinde yapılmaz; veritabanı adımları kısa işlemlerde (TransactionTemplate) çalışır.
 * İşletme her zaman oturumdaki kullanıcıdan bulunur, istemciden işletme kimliği alınmaz.
 */
@Service
public class CardSubscriptionService {

    private static final Logger log = LoggerFactory.getLogger(CardSubscriptionService.class);

    private static final String TOKEN_PATTERN = "[A-Za-z0-9-]{1,100}";
    private static final String UNREACHABLE = "Ödeme kuruluşuna ulaşılamadı. Birazdan yeniden deneyin.";

    private final PanelAccess access;
    private final CardSubscriptionRepository cards;
    private final InvoiceProfileRepository invoiceProfiles;
    private final CardSubscriptionSync sync;
    private final IyzicoClient iyzico;
    private final IyzicoProperties props;
    private final IyzicoPlans plans;
    private final AdminAuditService audit;
    private final AppProperties appProps;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final TransactionTemplate tx;

    public CardSubscriptionService(PanelAccess access, CardSubscriptionRepository cards,
                                   InvoiceProfileRepository invoiceProfiles,
                                   CardSubscriptionSync sync, IyzicoClient iyzico,
                                   IyzicoProperties props, IyzicoPlans plans,
                                   AdminAuditService audit, AppProperties appProps,
                                   ApplicationEventPublisher events, Clock clock,
                                   PlatformTransactionManager transactionManager) {
        this.access = access;
        this.cards = cards;
        this.invoiceProfiles = invoiceProfiles;
        this.sync = sync;
        this.iyzico = iyzico;
        this.props = props;
        this.plans = plans;
        this.audit = audit;
        this.appProps = appProps;
        this.events = events;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
    }

    private boolean available() {
        return props.active() && plans.complete();
    }

    /**
     * İlk ücret şimdi mi çekilir? Süre dolmuşsa evet. Yalnız ödeme bekleme günleriyle (GRACE_DAYS) açıksa da evet:
     * iptal edip yeniden kart giren ek gün kazanmasın. Süresi elle ileriye uzatılmış işletmeden erken çekilmez.
     */
    private static boolean chargesNow(Business b, List<CardSubscription> rows, LocalDate today) {
        LocalDate endsAt = b.getSubscriptionEndsAt();
        if (endsAt == null || endsAt.isBefore(today)) {
            return true;
        }
        return rows.stream().map(CardSubscription::getPaidUntil).anyMatch(paid -> paid != null
                && !paid.isAfter(today) && endsAt.isAfter(paid)
                && !endsAt.isAfter(paid.plusDays(CardSubscriptionSync.GRACE_DAYS)));
    }

    @Transactional(readOnly = true)
    public CardSubscriptionResponse get(CustomUserDetails user) {
        Business b = access.currentStaff(user).getBusiness();
        List<CardSubscription> rows = cards.findByBusinessIdOrderByIdDesc(b.getId());
        CardSubscription c = rows.stream().filter(CardSubscription::isRunning).findFirst().orElse(null);
        LocalDate today = LocalDate.now(clock);
        LocalDate endsAt = b.getSubscriptionEndsAt();

        LocalDate nextChargeOn;
        LocalDate graceEndsOn = null;
        boolean chargesNow;
        if (c == null) {
            chargesNow = chargesNow(b, rows, today);
            nextChargeOn = chargesNow ? today : (endsAt == null ? null : endsAt.plusDays(1));
        } else {
            chargesNow = c.getStatus() == CardSubscriptionStatus.PAST_DUE;
            nextChargeOn = nextChargeOn(c, endsAt, today);
            graceEndsOn = graceEndsOn(c);
        }

        return new CardSubscriptionResponse(
                available(),
                c == null ? null : c.getStatus().name(),
                c == null ? null : c.getPlan(),
                c == null ? null : c.getPeriod(),
                nextChargeOn,
                graceEndsOn,
                endsAt,
                b.isTrial(),
                chargesNow,
                b.getPlan());
    }

    private static LocalDate nextChargeOn(CardSubscription c, LocalDate endsAt, LocalDate today) {
        return switch (c.getStatus()) {
            case SCHEDULED -> (c.getPaidUntil() != null || endsAt == null || endsAt.isBefore(today))
                    ? today : endsAt.plusDays(1);
            case ACTIVE -> c.getPaidUntil();
            case PAST_DUE -> null;
            default -> null;
        };
    }

    private static LocalDate graceEndsOn(CardSubscription c) {
        if (c.getStatus() == CardSubscriptionStatus.PAST_DUE && c.getPaidUntil() != null) {
            return c.getPaidUntil().plusDays(CardSubscriptionSync.GRACE_DAYS);
        }
        return null;
    }

    /** Yönetici listesi için kart özetleri, tek sorguyla; kartı olmayan işletme haritada yoktur. */
    @Transactional(readOnly = true)
    public Map<Long, AdminCardResponse> adminCards(Collection<Business> list) {
        List<CardSubscription> rows = cards.findBySubscriptionRefIsNotNullAndBusinessIdIsNotNull();
        Map<Long, List<CardSubscription>> byBusiness = new HashMap<>();
        for (CardSubscription c : rows) {
            byBusiness.computeIfAbsent(c.getBusinessId(), k -> new ArrayList<>()).add(c);
        }
        LocalDate today = LocalDate.now(clock);
        Map<Long, AdminCardResponse> result = new HashMap<>();
        for (Business b : list) {
            List<CardSubscription> businessRows = byBusiness.get(b.getId());
            if (businessRows != null && !businessRows.isEmpty()) {
                AdminCardResponse card = adminCard(b, businessRows, today);
                if (card != null) {
                    result.put(b.getId(), card);
                }
            }
        }
        return result;
    }

    @Transactional(readOnly = true)
    public AdminCardResponse adminCard(Business b) {
        List<CardSubscription> rows = cards.findByBusinessIdOrderByIdDesc(b.getId()).stream()
                .filter(c -> c.getSubscriptionRef() != null)
                .toList();
        if (rows.isEmpty()) {
            return null;
        }
        return adminCard(b, rows, LocalDate.now(clock));
    }

    private AdminCardResponse adminCard(Business b, List<CardSubscription> rows, LocalDate today) {
        CardSubscription running = rows.stream()
                .filter(CardSubscription::isRunning)
                .max(Comparator.comparing(CardSubscription::getId))
                .orElse(null);
        if (running != null) {
            return new AdminCardResponse(running.getStatus().name(),
                    nextChargeOn(running, b.getSubscriptionEndsAt(), today),
                    graceEndsOn(running));
        }
        CardSubscription latest = rows.stream()
                .max(Comparator.comparing(CardSubscription::getCancelRequestedAt,
                                Comparator.nullsFirst(Comparator.<LocalDateTime>naturalOrder()))
                        .thenComparing(CardSubscription::getId))
                .orElse(null);
        if (latest == null) {
            return null;
        }
        boolean stopped = latest.getPastDueSince() != null
                && latest.getCancelRequestedAt() != null
                && (latest.getPaidUntil() == null
                || latest.getCancelRequestedAt().toLocalDate()
                .isAfter(latest.getPaidUntil().plusDays(CardSubscriptionSync.GRACE_DAYS)));
        return new AdminCardResponse(stopped ? "STOPPED" : "CANCELED", null, null);
    }

    public CardCheckoutResponse checkout(CustomUserDetails user, CardCheckoutRequest r) {
        if (!available()) {
            throw new BadRequestException("Kartla ödeme şu an açık değil");
        }

        InvoiceType invoiceType = r.invoiceType() == null ? InvoiceType.SAHIS : r.invoiceType();
        if (invoiceType == InvoiceType.SIRKET) {
            if (r.companyTitle() == null || r.companyTitle().isBlank()) {
                throw new BadRequestException("Şirket unvanı boş bırakılamaz");
            }
            String taxNumber = r.taxNumber() == null ? null : r.taxNumber().trim();
            if (!TaxNumber.valid(taxNumber)) {
                throw new BadRequestException("Vergi numarası geçersiz");
            }
            if (r.taxOffice() == null || r.taxOffice().isBlank()) {
                throw new BadRequestException("Vergi dairesi boş bırakılamaz");
            }
        }

        record Owner(Long businessId, String email) {
        }
        Owner owner = tx.execute(status -> {
            Business b = access.currentStaff(user).getBusiness();
            return new Owner(b.getId(), ownerEmail(b));
        });
        Long businessId = owner.businessId();

        // Doldurulmuş ama dönüşü kaybolmuş form olabilir; sonucu öğrenilmeden ikinci kez kart alınmaz.
        CardSubscription latest = tx.execute(status ->
                cards.findByBusinessIdOrderByIdDesc(businessId).stream().findFirst().orElse(null));
        if (latest != null && latest.getStatus() == CardSubscriptionStatus.FORM) {
            try {
                sync.sync(latest.getId(), false);
            } catch (RuntimeException e) {
                log.warn("Kart formu eşitlenemedi: id={} mesaj={}", latest.getId(), e.getMessage());
                throw new BadRequestException(UNREACHABLE);
            }
        }

        boolean startNow = Boolean.TRUE.equals(tx.execute(status -> {
            List<CardSubscription> rows = cards.findByBusinessIdOrderByIdDesc(businessId);
            if (rows.stream().anyMatch(CardSubscription::isRunning)) {
                throw new ConflictException("Kayıtlı bir kartınız zaten var");
            }
            Business b = access.currentStaff(user).getBusiness();
            boolean chargesNow = chargesNow(b, rows, LocalDate.now(clock));
            if (r.plan() == SubscriptionPlan.BASLANGIC && b.getPlan() == SubscriptionPlan.PRO
                    && !b.isTrial() && !chargesNow) {
                throw new BadRequestException("Pro paketiniz sürerken Başlangıç paketi seçilemez. Süreniz bitince seçebilirsiniz.");
            }
            return chargesNow;
        }));

        String phone = PhoneUtil.normalize(r.phone());
        if (!phone.startsWith("+")) {
            phone = "+90" + phone;
        }
        String firstName = r.firstName().trim();
        String lastName = r.lastName().trim();
        String contactName = invoiceType == InvoiceType.SIRKET
                ? r.companyTitle().trim()
                : (firstName + " " + lastName).trim();
        IyzicoClient.Customer customer = new IyzicoClient.Customer(
                firstName,
                lastName,
                owner.email(),
                phone,
                r.identityNumber().trim(),
                r.address().trim(),
                contactName,
                r.city().trim());

        IyzicoClient.CheckoutForm form = openForm(() -> iyzico.initializeCheckout(plans.ref(r.plan(), r.period()),
                customer, callbackUrl(), "hb-" + businessId + "-" + clock.millis(), startNow));
        tx.executeWithoutResult(status -> {
            CardSubscription c = new CardSubscription();
            c.setBusinessId(businessId);
            c.setPlan(r.plan());
            c.setPeriod(r.period());
            c.setStatus(CardSubscriptionStatus.FORM);
            c.setFormToken(form.token());
            c.setCreatedAt(LocalDateTime.now(clock));
            cards.save(c);

            InvoiceProfile p = invoiceProfiles.findById(businessId).orElseGet(InvoiceProfile::new);
            p.setBusinessId(businessId);
            p.setType(invoiceType);
            p.setFirstName(firstName);
            p.setLastName(lastName);
            if (invoiceType == InvoiceType.SIRKET) {
                p.setCompanyTitle(r.companyTitle().trim());
                p.setTaxNumber(r.taxNumber().trim());
                p.setTaxOffice(r.taxOffice().trim());
            } else {
                p.setCompanyTitle(null);
                p.setTaxNumber(null);
                p.setTaxOffice(r.taxOffice() != null && !r.taxOffice().isBlank() ? r.taxOffice().trim() : null);
            }
            p.setPhone(customer.gsmNumber());
            p.setAddress(r.address().trim());
            p.setCity(r.city().trim());
            p.setUpdatedAt(LocalDateTime.now(clock));
            invoiceProfiles.save(p);

            audit.log(owner.email(), access.currentStaff(user).getBusiness(), "KART_FORMU",
                    CardSubscriptionSync.label(c) + ", sözleşme onaylandı");
        });

        return new CardCheckoutResponse(form.token(), form.content(), startNow);
    }

    /** iyzico'dan kart formu ister; hatayı sahibin anlayacağı mesaja çevirir. */
    private static IyzicoClient.CheckoutForm openForm(Supplier<IyzicoClient.CheckoutForm> request) {
        try {
            IyzicoClient.CheckoutForm form = request.get();
            if (form.token() != null && !form.token().isBlank() && form.content() != null && !form.content().isBlank()) {
                return form;
            }
        } catch (IyzicoException e) {
            if (e.uncertain()) {
                throw new BadRequestException(UNREACHABLE);
            }
        }
        throw new BadRequestException("Kart formu açılamadı. Bilgilerinizi kontrol edip yeniden deneyin.");
    }

    public CardCheckoutResponse changeCard(CustomUserDetails user) {
        if (!available()) {
            throw new BadRequestException("Kartla ödeme şu an açık değil");
        }

        CardSubscription running = tx.execute(status -> {
            Business b = access.currentStaff(user).getBusiness();
            return cards.findByBusinessIdOrderByIdDesc(b.getId()).stream()
                    .filter(CardSubscription::isRunning)
                    .findFirst()
                    .orElse(null);
        });
        if (running == null) {
            throw new ResourceNotFoundException("Kayıtlı kart bulunamadı");
        }

        IyzicoClient.CheckoutForm form = openForm(() ->
                iyzico.initializeCardUpdate(running.getCustomerRef(), running.getSubscriptionRef(), callbackUrl()));
        tx.executeWithoutResult(status ->
                cards.findById(running.getId()).ifPresent(c -> c.setCardToken(form.token())));

        return new CardCheckoutResponse(form.token(), form.content(), running.getStatus() == CardSubscriptionStatus.PAST_DUE);
    }

    /**
     * Sahip kart aboneliğini iptal eder. Ödenmiş süre sonuna kadar işletme açık kalır, para iadesi yapılmaz.
     */
    @Transactional
    public void cancel(CustomUserDetails user) {
        Staff staff = access.currentStaff(user);
        Business b = staff.getBusiness();
        if (requestCancelFor(b.getId()) == 0) {
            throw new ResourceNotFoundException("Kayıtlı kart bulunamadı");
        }
        audit.log(ownerEmail(b), b, "KART_IPTAL", "sahip iptal etti");
    }

    /**
     * İşletmenin iptal edilebilir kart aboneliklerine iptal isteği yazar ve eşitlemeyi tetikler.
     * İşletme durdurulurken ya da silinirken de çağrılır, yoksa iyzico karttan çekmeye devam eder.
     */
    @Transactional
    public int requestCancelFor(Long businessId) {
        List<Long> ids = cards.findCancelableIds(businessId);
        if (ids.isEmpty()) {
            return 0;
        }
        cards.requestCancel(ids, LocalDateTime.now(clock));
        for (Long id : ids) {
            events.publishEvent(new CardSyncRequested(id));
        }
        return ids.size();
    }

    /**
     * iyzico'nun kart sayfasından dönüş; dönen metin web adresindeki sonuc değeridir.
     * "bekliyor": iyzico'ya ulaşılamadı ya da ödemenin sonucu henüz gelmedi; saatlik iş tamamlar.
     */
    public String handleReturn(String token) {
        if (token == null || !token.matches(TOKEN_PATTERN)) {
            return "hata";
        }

        Long id = tx.execute(status -> {
            CardSubscription c = cards.findByFormToken(token).orElse(null);
            if (c == null) {
                c = cards.findByCardToken(token).orElse(null);
                if (c != null) {
                    // Kart değişmiştir: ödeme bugün yeniden denenebilsin.
                    c.setLastAttemptOn(null);
                    c.setCardToken(null);
                    cards.save(c);
                }
            }
            return c == null ? null : c.getId();
        });
        if (id == null) {
            return "hata";
        }

        try {
            sync.sync(id, true);
        } catch (RuntimeException e) {
            log.warn("Kart dönüşü eşitlenemedi: id={} mesaj={}", id, e.getMessage());
            return "bekliyor";
        }

        CardSubscription after = tx.execute(status -> cards.findById(id).orElse(null));
        if (after == null || !after.isRunning() || after.getStatus() == CardSubscriptionStatus.PAST_DUE) {
            return "hata";
        }
        return after.getStatus() == CardSubscriptionStatus.ACTIVE && after.getPaidUntil() == null ? "bekliyor" : "tamam";
    }

    /**
     * iyzico bildirimi: kayıt varsa hemen eşitle. Yoksa kart formu dönüşü henüz işlenmemiş olabilir; saatlik iş bulur.
     */
    public void handleNotification(String subscriptionRef) {
        if (subscriptionRef == null || subscriptionRef.isBlank()) {
            log.warn("iyzico bildirimi abonelik kodu olmadan geldi");
            return;
        }
        Long id = tx.execute(status ->
                cards.findBySubscriptionRef(subscriptionRef).map(CardSubscription::getId).orElse(null));
        if (id == null) {
            log.warn("iyzico bildirimi bilinmeyen abonelik için geldi");
            return;
        }
        events.publishEvent(new CardSyncRequested(id));
    }

    private String callbackUrl() {
        return appProps.publicBaseUrl() + "/api/public/iyzico/callback";
    }

    private static String ownerEmail(Business b) {
        return b.getStaff().stream()
                .filter(Staff::isOwner)
                .map(Staff::getEmail)
                .filter(e -> e != null && !e.isBlank())
                .findFirst()
                .orElse(null);
    }
}
