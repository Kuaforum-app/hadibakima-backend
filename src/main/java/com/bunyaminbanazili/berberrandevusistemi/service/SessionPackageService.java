package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.SaloonService;
import com.bunyaminbanazili.berberrandevusistemi.entity.SessionPackage;
import com.bunyaminbanazili.berberrandevusistemi.entity.SessionPackageUsage;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.enums.SessionPackageStatus;
import com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException;
import com.bunyaminbanazili.berberrandevusistemi.exception.ForbiddenException;
import com.bunyaminbanazili.berberrandevusistemi.exception.ResourceNotFoundException;
import com.bunyaminbanazili.berberrandevusistemi.repository.AppointmentRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.SaloonServiceRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.SessionPackageRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.SessionPackageUsageRepository;
import com.bunyaminbanazili.berberrandevusistemi.request.CreateSessionPackageRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.UpdateSessionPackageRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.UseSessionRequest;
import com.bunyaminbanazili.berberrandevusistemi.response.SessionPackageDetailResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.SessionPackageResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.SessionPackageUsageResponse;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import com.bunyaminbanazili.berberrandevusistemi.util.PhoneUtil;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

@Service
public class SessionPackageService {

    private static final Locale TR = Locale.forLanguageTag("tr");

    private final SessionPackageRepository packageRepository;
    private final SessionPackageUsageRepository usageRepository;
    private final BusinessRepository businessRepository;
    private final SaloonServiceRepository serviceRepository;
    private final AppointmentRepository appointmentRepository;
    private final PanelAccess access;
    private final Clock clock;

    public SessionPackageService(SessionPackageRepository packageRepository,
                                 SessionPackageUsageRepository usageRepository,
                                 BusinessRepository businessRepository,
                                 SaloonServiceRepository serviceRepository,
                                 AppointmentRepository appointmentRepository,
                                 PanelAccess access,
                                 Clock clock) {
        this.packageRepository = packageRepository;
        this.usageRepository = usageRepository;
        this.businessRepository = businessRepository;
        this.serviceRepository = serviceRepository;
        this.appointmentRepository = appointmentRepository;
        this.access = access;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<SessionPackageResponse> list(CustomUserDetails user, String status, String rawPhone, String q) {
        List<SessionPackage> all = packageRepository.findByBusinessIdOrdered(user.getBusinessId());

        String normalizedPhone = PhoneUtil.normalizeOptional(rawPhone);
        if (normalizedPhone != null) {
            all = all.stream().filter(p -> normalizedPhone.equals(p.getCustomerPhone())).toList();
        }

        if (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status)) {
            SessionPackageStatus target = parseStatus(status);
            all = all.stream().filter(p -> p.getStatus() == target).toList();
        }

        if (q != null && !q.isBlank()) {
            String query = q.trim().toLowerCase(TR);
            all = all.stream().filter(p ->
                    containsTr(p.getTitle(), query)
                            || containsTr(p.getCustomerName(), query)
                            || (p.getCustomerPhone() != null && p.getCustomerPhone().contains(query))
                            || containsTr(p.getNote(), query)
            ).toList();
        }

        return all.stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public SessionPackageDetailResponse detail(CustomUserDetails user, Long id) {
        SessionPackage pkg = findOwned(user, id);
        return toDetail(pkg);
    }

    @Transactional
    public SessionPackageResponse create(CustomUserDetails user, CreateSessionPackageRequest req) {
        Business business = businessRepository.findById(user.getBusinessId())
                .orElseThrow(() -> new ResourceNotFoundException("İşletme bulunamadı"));
        String phone = PhoneUtil.normalize(req.customerPhone());
        validateAmounts(req.totalPrice(), req.paidAmount());

        SaloonService service = null;
        if (req.serviceId() != null) {
            service = serviceRepository.findByIdAndBusinessId(req.serviceId(), business.getId())
                    .orElseThrow(() -> new BadRequestException("Seçilen hizmet bu işletmeye ait değil"));
        }

        LocalDateTime now = LocalDateTime.now(clock);
        SessionPackage pkg = new SessionPackage();
        pkg.setBusiness(business);
        pkg.setCustomerName(req.customerName().trim());
        pkg.setCustomerPhone(phone);
        pkg.setTitle(req.title().trim());
        pkg.setService(service);
        pkg.setTotalSessions(req.totalSessions());
        pkg.setCompletedSessions(0);
        pkg.setTotalPrice(req.totalPrice());
        pkg.setPaidAmount(req.paidAmount());
        pkg.setStatus(SessionPackageStatus.ACTIVE);
        pkg.setExpiresOn(req.expiresOn());
        pkg.setNote(cleanOptional(req.note()));
        pkg.setCreatedByStaffId(user.getStaffId());
        pkg.setCreatedAt(now);
        pkg.setUpdatedAt(now);

        packageRepository.save(pkg);
        return toResponse(pkg);
    }

    @Transactional
    public SessionPackageResponse update(CustomUserDetails user, Long id, UpdateSessionPackageRequest req) {
        SessionPackage pkg = findOwned(user, id);

        if (req.title() != null) {
            String trimmed = req.title().trim();
            if (trimmed.isEmpty()) throw new BadRequestException("Paket adı boş bırakılamaz");
            pkg.setTitle(trimmed);
        }

        if (req.totalSessions() != null) {
            if (req.totalSessions() < pkg.getCompletedSessions()) {
                throw new BadRequestException("Toplam seans, tamamlanan seans sayısından (" + pkg.getCompletedSessions() + ") az olamaz");
            }
            pkg.setTotalSessions(req.totalSessions());
        }

        BigDecimal nextTotalPrice = req.totalPrice() != null ? req.totalPrice() : pkg.getTotalPrice();
        BigDecimal nextPaidAmount = req.paidAmount() != null ? req.paidAmount() : pkg.getPaidAmount();
        validateAmounts(nextTotalPrice, nextPaidAmount);
        pkg.setTotalPrice(nextTotalPrice);
        pkg.setPaidAmount(nextPaidAmount);

        if (Boolean.TRUE.equals(req.clearExpiresOn())) {
            pkg.setExpiresOn(null);
        } else if (req.expiresOn() != null) {
            pkg.setExpiresOn(req.expiresOn());
        }

        if (req.note() != null) {
            pkg.setNote(cleanOptional(req.note()));
        }

        if (req.status() != null) {
            pkg.setStatus(req.status());
        } else if (pkg.getStatus() != SessionPackageStatus.CANCELED) {
            pkg.setStatus(pkg.getCompletedSessions() >= pkg.getTotalSessions()
                    ? SessionPackageStatus.COMPLETED
                    : SessionPackageStatus.ACTIVE);
        }

        pkg.setUpdatedAt(LocalDateTime.now(clock));
        packageRepository.save(pkg);
        return toResponse(pkg);
    }

    @Transactional
    public SessionPackageDetailResponse useSession(CustomUserDetails user, Long id, UseSessionRequest req) {
        SessionPackage pkg = findOwned(user, id);
        if (pkg.getStatus() == SessionPackageStatus.CANCELED) {
            throw new BadRequestException("İptal edilmiş paketten seans düşülemez");
        }
        if (pkg.getCompletedSessions() >= pkg.getTotalSessions()) {
            throw new BadRequestException("Bu paketteki tüm seanslar tamamlandı");
        }

        Long appointmentId = req != null ? req.appointmentId() : null;
        if (appointmentId != null) {
            appointmentRepository.findByIdAndBusinessId(appointmentId, user.getBusinessId())
                    .orElseThrow(() -> new BadRequestException("Seçilen randevu bu işletmeye ait değil"));
        }

        Staff actor = access.currentStaff(user);
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime usedAt = req != null && req.usedAt() != null ? req.usedAt() : now;

        int nextNumber = pkg.getCompletedSessions() + 1;
        SessionPackageUsage usage = new SessionPackageUsage();
        usage.setSessionPackage(pkg);
        usage.setBusinessId(user.getBusinessId());
        usage.setSessionNumber(nextNumber);
        usage.setUsedAt(usedAt);
        usage.setStaffId(actor.getId());
        usage.setStaffName(actor.getFullName());
        usage.setAppointmentId(appointmentId);
        usage.setNote(req != null ? cleanOptional(req.note()) : null);
        usageRepository.save(usage);

        pkg.setCompletedSessions(nextNumber);
        if (nextNumber >= pkg.getTotalSessions()) {
            pkg.setStatus(SessionPackageStatus.COMPLETED);
        }
        pkg.setUpdatedAt(now);
        packageRepository.save(pkg);

        return toDetail(pkg);
    }

    @Transactional
    public SessionPackageDetailResponse undoUsage(CustomUserDetails user, Long packageId, Long usageId) {
        SessionPackage pkg = findOwned(user, packageId);
        SessionPackageUsage usage = usageRepository
                .findByIdAndSessionPackageIdAndBusinessId(usageId, pkg.getId(), user.getBusinessId())
                .orElseThrow(() -> new ResourceNotFoundException("Seans kaydı bulunamadı"));

        usageRepository.delete(usage);
        usageRepository.flush();

        // Kalan kayıtları zamana göre 1..N yeniden numaralandır
        List<SessionPackageUsage> remaining = usageRepository
                .findBySessionPackageIdAndBusinessIdOrderBySessionNumberDescUsedAtDesc(pkg.getId(), user.getBusinessId())
                .stream()
                .sorted(Comparator.comparing(SessionPackageUsage::getUsedAt).thenComparing(SessionPackageUsage::getId))
                .toList();
        for (int i = 0; i < remaining.size(); i++) {
            SessionPackageUsage u = remaining.get(i);
            if (u.getSessionNumber() != i + 1) {
                u.setSessionNumber(i + 1);
                usageRepository.save(u);
            }
        }

        pkg.setCompletedSessions(remaining.size());
        if (pkg.getStatus() == SessionPackageStatus.COMPLETED && pkg.getCompletedSessions() < pkg.getTotalSessions()) {
            pkg.setStatus(SessionPackageStatus.ACTIVE);
        }
        pkg.setUpdatedAt(LocalDateTime.now(clock));
        packageRepository.save(pkg);

        return toDetail(pkg);
    }

    @Transactional
    public void delete(CustomUserDetails user, Long id) {
        if (!user.isOwner()) {
            throw new ForbiddenException("Paket silme yalnız işletme sahibi içindir");
        }
        SessionPackage pkg = findOwned(user, id);
        packageRepository.delete(pkg);
    }

    private SessionPackage findOwned(CustomUserDetails user, Long id) {
        return packageRepository.findByIdAndBusinessId(id, user.getBusinessId())
                .orElseThrow(() -> new ResourceNotFoundException("Seans paketi bulunamadı"));
    }

    private SessionPackageDetailResponse toDetail(SessionPackage pkg) {
        List<SessionPackageUsageResponse> usages = usageRepository
                .findBySessionPackageIdAndBusinessIdOrderBySessionNumberDescUsedAtDesc(pkg.getId(), pkg.getBusiness().getId())
                .stream()
                .map(u -> new SessionPackageUsageResponse(
                        u.getId(),
                        u.getSessionNumber(),
                        u.getUsedAt(),
                        u.getStaffId(),
                        u.getStaffName(),
                        u.getAppointmentId(),
                        u.getNote()
                ))
                .toList();
        return new SessionPackageDetailResponse(toResponse(pkg), usages);
    }

    private SessionPackageResponse toResponse(SessionPackage pkg) {
        int remainingSessions = Math.max(0, pkg.getTotalSessions() - pkg.getCompletedSessions());
        BigDecimal remainingAmount = null;
        if (pkg.getTotalPrice() != null) {
            BigDecimal paid = pkg.getPaidAmount() != null ? pkg.getPaidAmount() : BigDecimal.ZERO;
            remainingAmount = pkg.getTotalPrice().subtract(paid).max(BigDecimal.ZERO);
        }
        SaloonService service = pkg.getService();
        return new SessionPackageResponse(
                pkg.getId(),
                pkg.getCustomerName(),
                pkg.getCustomerPhone(),
                pkg.getTitle(),
                service != null ? service.getId() : null,
                service != null ? service.getName() : null,
                pkg.getTotalSessions(),
                pkg.getCompletedSessions(),
                remainingSessions,
                pkg.getTotalPrice(),
                pkg.getPaidAmount(),
                remainingAmount,
                pkg.getStatus(),
                pkg.getExpiresOn(),
                pkg.getNote(),
                pkg.getCreatedAt(),
                pkg.getUpdatedAt()
        );
    }

    private static void validateAmounts(BigDecimal totalPrice, BigDecimal paidAmount) {
        if (totalPrice != null && totalPrice.compareTo(BigDecimal.ZERO) < 0) {
            throw new BadRequestException("Toplam tutar negatif olamaz");
        }
        if (paidAmount != null && paidAmount.compareTo(BigDecimal.ZERO) < 0) {
            throw new BadRequestException("Ödenen tutar negatif olamaz");
        }
        if (totalPrice != null && paidAmount != null && paidAmount.compareTo(totalPrice) > 0) {
            throw new BadRequestException("Ödenen tutar toplam tutardan fazla olamaz");
        }
    }

    private static SessionPackageStatus parseStatus(String raw) {
        try {
            return SessionPackageStatus.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Geçersiz paket durumu: " + raw);
        }
    }

    private static String cleanOptional(String raw) {
        if (raw == null || raw.isBlank()) return null;
        return raw.trim();
    }

    private static boolean containsTr(String text, String queryLower) {
        return text != null && text.toLowerCase(TR).contains(queryLower);
    }
}
