package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.exception.ResourceNotFoundException;
import com.bunyaminbanazili.berberrandevusistemi.mapper.DtoMapper;
import com.bunyaminbanazili.berberrandevusistemi.repository.AppointmentRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessRepository;
import com.bunyaminbanazili.berberrandevusistemi.request.CreateBusinessRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.UpdateSubscriptionRequest;
import com.bunyaminbanazili.berberrandevusistemi.response.AdminBusinessResponse;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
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

    public AdminService(BusinessRepository businessRepository, OnboardingService onboardingService,
                        DtoMapper mapper, Clock clock, AppointmentRepository appointments) {
        this.appointments = appointments;
        this.businessRepository = businessRepository;
        this.onboardingService = onboardingService;
        this.mapper = mapper;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<AdminBusinessResponse> list() {
        Map<Long, Long> recent = recentCounts();
        return businessRepository.findAll(Sort.by(Sort.Direction.DESC, "id")).stream()
                .map(b -> toResponse(b, recent.getOrDefault(b.getId(), 0L))).toList();
    }

    private Map<Long, Long> recentCounts() {
        Map<Long, Long> m = new HashMap<>();
        for (Object[] row : appointments.countCreatedSinceByBusiness(java.time.LocalDateTime.now(clock).minusDays(30))) {
            m.put((Long) row[0], ((Number) row[1]).longValue());
        }
        return m;
    }

    /** Ödemesi alınmış işletmeyi direkt açar (deneme değil). */
    @Transactional
    public AdminBusinessResponse create(CreateBusinessRequest r) {
        int years = r.subscriptionYears() != null ? r.subscriptionYears() : 1;
        Business b = onboardingService.createBusiness(r.businessName(), r.slug(), r.ownerFullName(), r.ownerEmail(),
                r.ownerPassword(), r.ownerPhone(), LocalDate.now(clock).plusYears(years), false);
        return toResponse(b);
    }

    @Transactional
    public AdminBusinessResponse update(Long id, UpdateSubscriptionRequest r) {
        Business b = businessRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("İşletme bulunamadı"));
        if (r.endsAt() != null) {
            b.setSubscriptionEndsAt(r.endsAt());
        }
        if (r.extendYears() != null) {
            LocalDate today = LocalDate.now(clock);
            LocalDate base = b.getSubscriptionEndsAt() == null || b.getSubscriptionEndsAt().isBefore(today)
                    ? today : b.getSubscriptionEndsAt();
            b.setSubscriptionEndsAt(base.plusYears(r.extendYears()));
            // Ödeme alındı: deneme sürümünden çıkar
            b.setTrial(false);
        }
        if (r.active() != null) b.setActive(r.active());
        if (r.trial() != null) b.setTrial(r.trial());
        // Yönetici sayfayı elle yayına alabilir / kaldırabilir (örn. sahte kayıt)
        if (r.published() != null) b.setPublished(r.published());
        if (r.smsEnabled() != null) b.setSmsEnabled(r.smsEnabled());
        return toResponse(b);
    }

    private AdminBusinessResponse toResponse(Business b) {
        return toResponse(b, recentCounts().getOrDefault(b.getId(), 0L));
    }

    private AdminBusinessResponse toResponse(Business b, long recent) {
        Staff owner = b.getStaff().stream().filter(Staff::isOwner).findFirst().orElse(null);
        return new AdminBusinessResponse(b.getId(), b.getName(), b.getSlug(), mapper.publicUrl(b.getSlug()),
                owner != null ? owner.getFullName() : null, owner != null ? owner.getEmail() : null,
                b.getStaff().size(), b.isActive(), b.getSubscriptionEndsAt(),
                b.isOpenForBooking(LocalDate.now(clock)), b.isTrial(), b.getCreatedAt(), b.isPublished(),
                b.isSmsEnabled(), owner != null ? owner.getPhoneNumber() : null, recent);
    }
}
