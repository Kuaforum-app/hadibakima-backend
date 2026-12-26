package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.billing.CardSubscriptionService;
import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException;
import com.bunyaminbanazili.berberrandevusistemi.exception.ResourceNotFoundException;
import com.bunyaminbanazili.berberrandevusistemi.mapper.DtoMapper;
import com.bunyaminbanazili.berberrandevusistemi.repository.AppointmentRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessPaymentRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessRepository;
import com.bunyaminbanazili.berberrandevusistemi.request.CreateBusinessRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.DeleteBusinessRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.UpdateSubscriptionRequest;
import com.bunyaminbanazili.berberrandevusistemi.response.AdminBusinessResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.AdminCardResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.AdminOverviewResponse;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Platform yöneticisi (sen): işletmeleri listeler, ödeme gelince aboneliği uzatır, gerekirse durdurur.
 * İşletmeler normalde mobil uygulamadan kendileri kaydolur (deneme süresiyle); buradan da açılabilir.
 */
@Service
public class AdminService {

    private final BusinessRepository businessRepository;
    private final OnboardingService onboardingService;
    private final DtoMapper mapper;
    private final Clock clock;
    private final AppointmentRepository appointments;
    private final AdminAuditService audit;
    private final BusinessPaymentRepository payments;
    private final AccountDeletionService accountDeletionService;
    private final CardSubscriptionService cardSubscriptions;
    private final AppProperties props;

    public AdminService(BusinessRepository businessRepository, OnboardingService onboardingService,
                        DtoMapper mapper, Clock clock, AppointmentRepository appointments,
                        AdminAuditService audit, BusinessPaymentRepository payments,
                        AccountDeletionService accountDeletionService, CardSubscriptionService cardSubscriptions,
                        AppProperties props) {
        this.appointments = appointments;
        this.businessRepository = businessRepository;
        this.onboardingService = onboardingService;
        this.mapper = mapper;
        this.clock = clock;
        this.audit = audit;
        this.payments = payments;
        this.accountDeletionService = accountDeletionService;
        this.cardSubscriptions = cardSubscriptions;
        this.props = props;
    }

    @Transactional(readOnly = true)
    public List<AdminBusinessResponse> list() {
        Map<Long, Long> recent = recentCounts();
        List<Business> all = businessRepository.findAll(Sort.by(Sort.Direction.DESC, "id"));
        Map<Long, AdminCardResponse> cardMap = cardSubscriptions.adminCards(all);
        return all.stream()
                .map(b -> toResponse(b, recent.getOrDefault(b.getId(), 0L), cardMap.get(b.getId()))).toList();
    }

    private Map<Long, Long> recentCounts() {
        Map<Long, Long> m = new HashMap<>();
        for (Object[] row : appointments.countCreatedSinceByBusiness(java.time.LocalDateTime.now(clock).minusDays(30))) {
            m.put((Long) row[0], ((Number) row[1]).longValue());
        }
        return m;
    }

    /** Ödemesi alınmış işletmeyi direkt açar; trial true ise ücretsiz denemeyle açar. */
    @Transactional
    public AdminBusinessResponse create(String actor, CreateBusinessRequest r) {
        boolean trial = Boolean.TRUE.equals(r.trial());
        int years = r.subscriptionYears() != null ? r.subscriptionYears() : 1;
        LocalDate endsAt = trial
                ? LocalDate.now(clock).plusDays(props.trialDays())
                : LocalDate.now(clock).plusYears(years);
        Business b = onboardingService.createBusiness(r.businessName(), r.slug(), r.ownerFullName(), r.ownerEmail(),
                r.ownerPassword(), r.ownerPhone(), endsAt, trial);
        if (r.plan() != null) b.setPlan(r.plan());
        audit.log(actor, b, "ISLETME_ACILDI", trial ? "deneme" : years + " yil");
        return toResponse(b);
    }

    @Transactional
    public AdminBusinessResponse update(String actor, Long id, UpdateSubscriptionRequest r) {
        Business b = findBusiness(id);
        if (r.extendYears() != null && r.extendMonths() != null) {
            throw new BadRequestException("Uzatma için yıl ya da ay seç, ikisi birden olmaz");
        }
        StringBuilder detail = new StringBuilder();
        boolean first = true;

        if (r.endsAt() != null) {
            b.setSubscriptionEndsAt(r.endsAt());
            append(detail, first, "endsAt=" + r.endsAt());
            first = false;
        }
        LocalDate extendBase = null;
        if (r.extendYears() != null || r.extendMonths() != null) {
            LocalDate today = LocalDate.now(clock);
            extendBase = b.getSubscriptionEndsAt() == null || b.getSubscriptionEndsAt().isBefore(today)
                    ? today : b.getSubscriptionEndsAt();
        }
        if (r.extendYears() != null) {
            b.setSubscriptionEndsAt(extendBase.plusYears(r.extendYears()));
            // Ödeme alındı: deneme sürümünden çıkar
            b.setTrial(false);
            append(detail, first, "extendYears=" + r.extendYears());
            first = false;
        }
        if (r.extendMonths() != null) {
            b.setSubscriptionEndsAt(extendBase.plusMonths(r.extendMonths()));
            // Ödeme alındı: deneme sürümünden çıkar
            b.setTrial(false);
            append(detail, first, "extendMonths=" + r.extendMonths());
            first = false;
        }
        if (r.active() != null) {
            b.setActive(r.active());
            if (!r.active()) {
                // İşletme durduruldu: iyzico karttan çekmeye devam etmesin.
                cardSubscriptions.requestCancelFor(id);
            }
            append(detail, first, "active=" + r.active());
            first = false;
        }
        if (r.trial() != null) {
            b.setTrial(r.trial());
            append(detail, first, "trial=" + r.trial());
            first = false;
        }
        // Yönetici sayfayı elle yayına alabilir / kaldırabilir (örn. sahte kayıt)
        if (r.published() != null) {
            b.setPublished(r.published());
            append(detail, first, "published=" + r.published());
            first = false;
        }
        if (r.plan() != null) {
            b.setPlan(r.plan());
            append(detail, first, "plan=" + r.plan());
            first = false;
        }
        if (r.followUpOn() != null) {
            b.setFollowUpOn(r.followUpOn());
            append(detail, first, "followUpOn=" + r.followUpOn());
            first = false;
        }
        if (Boolean.TRUE.equals(r.clearFollowUp())) {
            b.setFollowUpOn(null);
            append(detail, first, "clearFollowUp=true");
            first = false;
        }

        if (!first) {
            audit.log(actor, b, "ABONELIK_GUNCELLENDI", detail.toString());
        }
        return toResponse(b);
    }

    @Transactional
    public void delete(String actor, Long id, DeleteBusinessRequest r) {
        Business b = findBusiness(id);
        if (!r.confirmSlug().trim().equals(b.getSlug())) {
            throw new BadRequestException("Onay için işletmenin adres adını (slug) aynen yaz");
        }
        if (b.isActive()) {
            throw new BadRequestException("Önce işletmeyi durdur, sonra sil");
        }
        audit.log(actor, b, "DELETE", "slug=" + b.getSlug());
        accountDeletionService.deleteBusinessData(b);
    }

    private void append(StringBuilder sb, boolean first, String value) {
        if (!first) {
            sb.append(", ");
        }
        sb.append(value);
    }

    private AdminBusinessResponse toResponse(Business b) {
        return toResponse(b, recentCounts().getOrDefault(b.getId(), 0L), cardSubscriptions.adminCard(b));
    }

    private AdminBusinessResponse toResponse(Business b, long recent, AdminCardResponse card) {
        Staff owner = b.getStaff().stream().filter(Staff::isOwner).findFirst().orElse(null);
        LocalDateTime lastSeenAt = b.getStaff().stream()
                .map(Staff::getLastSeenAt)
                .filter(java.util.Objects::nonNull)
                .max(LocalDateTime::compareTo)
                .orElse(null);
        return new AdminBusinessResponse(b.getId(), b.getName(), b.getSlug(), mapper.publicUrl(b.getSlug()),
                owner != null ? owner.getFullName() : null, owner != null ? owner.getEmail() : null,
                b.getStaff().size(), b.isActive(), b.getSubscriptionEndsAt(),
                b.isOpenForBooking(LocalDate.now(clock)), b.isTrial(), b.getPlan(), b.getCreatedAt(), b.isPublished(),
                owner != null ? owner.getPhoneNumber() : null, recent,
                b.getFollowUpOn(), lastSeenAt, card);
    }

    // shortcut: ozet tum listeyi bellekte sayar; binlerce isletmede tek sorguya cevrilir
    @Transactional(readOnly = true)
    public AdminOverviewResponse overview() {
        List<AdminBusinessResponse> all = list();
        LocalDate today = LocalDate.now(clock);

        long totalBusinesses = all.size();
        long activeTrials = 0;
        long paying = 0;
        long trialsEndingIn7Days = 0;
        long expired = 0;
        long stopped = 0;
        long newLast7Days = 0;
        long usedLast30Days = 0;

        for (AdminBusinessResponse b : all) {
            if (b.active()) {
                if (b.trial() && b.subscriptionActive()) {
                    activeTrials++;
                    if (b.subscriptionEndsAt() != null
                            && !b.subscriptionEndsAt().isBefore(today)
                            && !b.subscriptionEndsAt().isAfter(today.plusDays(7))) {
                        trialsEndingIn7Days++;
                    }
                } else if (!b.trial() && b.subscriptionActive()) {
                    paying++;
                } else if (!b.subscriptionActive()) {
                    expired++;
                }
            } else {
                stopped++;
            }
            if (b.createdAt() != null && !b.createdAt().toLocalDate().isBefore(today.minusDays(7))) {
                newLast7Days++;
            }
            if (b.appointmentsLast30Days() > 0) {
                usedLast30Days++;
            }
        }

        BigDecimal revenueThisMonth = payments.sumBetween(today.withDayOfMonth(1), today);
        BigDecimal revenueLastMonth = payments.sumBetween(
                today.minusMonths(1).withDayOfMonth(1),
                today.withDayOfMonth(1).minusDays(1)
        );

        List<AdminBusinessResponse> followUpsDue = all.stream()
                .filter(b -> b.followUpOn() != null && !b.followUpOn().isAfter(today))
                .sorted((a, b) -> a.followUpOn().compareTo(b.followUpOn()))
                .toList();

        return new AdminOverviewResponse(totalBusinesses, activeTrials, paying, trialsEndingIn7Days,
                expired, stopped, newLast7Days, usedLast30Days,
                revenueThisMonth, revenueLastMonth, followUpsDue, audit.openCardDuplicates());
    }

    @Transactional(readOnly = true)
    public Business findBusiness(Long id) {
        return businessRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("İşletme bulunamadı"));
    }
}
