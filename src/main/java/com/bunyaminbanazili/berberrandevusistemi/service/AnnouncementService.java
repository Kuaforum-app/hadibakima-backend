package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.entity.Announcement;
import com.bunyaminbanazili.berberrandevusistemi.entity.AnnouncementRecipient;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.enums.AnnouncementAudience;
import com.bunyaminbanazili.berberrandevusistemi.enums.AnnouncementKind;
import com.bunyaminbanazili.berberrandevusistemi.enums.AnnouncementRecipientStatus;
import com.bunyaminbanazili.berberrandevusistemi.exception.ResourceNotFoundException;
import com.bunyaminbanazili.berberrandevusistemi.mapper.DtoMapper;
import com.bunyaminbanazili.berberrandevusistemi.privacy.DataRetentionJob;
import com.bunyaminbanazili.berberrandevusistemi.repository.AnnouncementRecipientRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.AnnouncementRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessRepository;
import com.bunyaminbanazili.berberrandevusistemi.request.CreateAnnouncementRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.UpdateAnnouncementRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.UpdateRecipientStatusRequest;
import com.bunyaminbanazili.berberrandevusistemi.response.*;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.*;

/** İşletme vitrin duyuruları ve hedef kitleli toplu müşteri bilgilendirme sırası (V34). */
@Service
public class AnnouncementService {

    private final AnnouncementRepository announcements;
    private final AnnouncementRecipientRepository recipients;
    private final BusinessRepository businesses;
    private final CustomerService customerService;
    private final PanelAccess access;
    private final DtoMapper dtoMapper;
    private final Clock clock;

    public AnnouncementService(AnnouncementRepository announcements,
                               AnnouncementRecipientRepository recipients,
                               BusinessRepository businesses,
                               CustomerService customerService,
                               PanelAccess access,
                               DtoMapper dtoMapper,
                               Clock clock) {
        this.announcements = announcements;
        this.recipients = recipients;
        this.businesses = businesses;
        this.customerService = customerService;
        this.access = access;
        this.dtoMapper = dtoMapper;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public AudiencePreviewResponse audiencePreview(CustomUserDetails user) {
        List<CustomerDirectoryItemResponse> all = validCustomers(user);
        long upcoming = all.stream().filter(c -> matchesAudience(c, AnnouncementAudience.UPCOMING)).count();
        long overdue = all.stream().filter(c -> matchesAudience(c, AnnouncementAudience.OVERDUE)).count();
        long regular = all.stream().filter(c -> matchesAudience(c, AnnouncementAudience.REGULAR)).count();
        return new AudiencePreviewResponse(all.size(), upcoming, overdue, regular);
    }

    @Transactional(readOnly = true)
    public List<AnnouncementResponse> list(CustomUserDetails user) {
        List<Announcement> list = announcements.findByBusinessIdOrderByCreatedAtDescIdDesc(user.getBusinessId());
        Map<Long, long[]> counts = loadCounts(user.getBusinessId());
        return list.stream()
                .map(a -> toSummary(a, counts.getOrDefault(a.getId(), new long[3])))
                .toList();
    }

    @Transactional(readOnly = true)
    public AnnouncementDetailResponse detail(CustomUserDetails user, Long id) {
        Announcement a = announcements.findByIdAndBusinessId(id, user.getBusinessId())
                .orElseThrow(() -> new ResourceNotFoundException("Duyuru bulunamadı"));
        List<AnnouncementRecipient> list = recipients.findByAnnouncementIdOrderByIdAsc(a.getId());
        return toDetail(a, list);
    }

    @Transactional
    public AnnouncementDetailResponse create(CustomUserDetails user, CreateAnnouncementRequest req) {
        Business business = businesses.findById(user.getBusinessId())
                .orElseThrow(() -> new ResourceNotFoundException("İşletme bulunamadı"));
        Staff creator = access.currentStaff(user);
        LocalDateTime now = LocalDateTime.now(clock);

        Announcement a = new Announcement();
        a.setBusiness(business);
        a.setTitle(req.title().trim());
        a.setMessage(req.message().trim());
        a.setKind(req.kind() != null ? req.kind() : AnnouncementKind.GENERAL);
        AnnouncementAudience audience = req.audience() != null ? req.audience() : AnnouncementAudience.ALL;
        a.setAudience(audience);
        boolean show = req.showOnShowcase() != null ? req.showOnShowcase() : true;
        a.setShowOnShowcase(audience == AnnouncementAudience.SHOWCASE_ONLY || show);
        a.setActive(true);
        if (req.expiresInDays() != null) {
            a.setExpiresAt(now.plusDays(req.expiresInDays()));
        }
        a.setCreatedByStaffId(creator.getId());
        a.setCreatedByName(creator.getFullName());
        a.setCreatedAt(now);
        a.setUpdatedAt(now);

        Announcement saved = announcements.save(a);

        List<AnnouncementRecipient> savedRecipients = new ArrayList<>();
        if (audience != AnnouncementAudience.SHOWCASE_ONLY) {
            List<CustomerDirectoryItemResponse> targets = validCustomers(user).stream()
                    .filter(c -> matchesAudience(c, audience))
                    .toList();
            Set<String> seenPhones = new HashSet<>();
            List<AnnouncementRecipient> toSave = new ArrayList<>();
            for (CustomerDirectoryItemResponse c : targets) {
                if (!seenPhones.add(c.phone())) continue;
                AnnouncementRecipient r = new AnnouncementRecipient();
                r.setAnnouncement(saved);
                r.setBusiness(business);
                String name = (c.name() == null || c.name().isBlank()) ? "Müşteri" : c.name().trim();
                r.setCustomerName(name.length() > 120 ? name.substring(0, 120) : name);
                r.setCustomerPhone(c.phone());
                r.setStatus(AnnouncementRecipientStatus.PENDING);
                toSave.add(r);
            }
            if (!toSave.isEmpty()) {
                savedRecipients = recipients.saveAll(toSave);
            }
        }

        return toDetail(saved, savedRecipients);
    }

    @Transactional
    public AnnouncementResponse update(CustomUserDetails user, Long id, UpdateAnnouncementRequest req) {
        Announcement a = announcements.findByIdAndBusinessId(id, user.getBusinessId())
                .orElseThrow(() -> new ResourceNotFoundException("Duyuru bulunamadı"));
        LocalDateTime now = LocalDateTime.now(clock);

        if (req.title() != null && !req.title().isBlank()) {
            a.setTitle(req.title().trim());
        }
        if (req.message() != null && !req.message().isBlank()) {
            a.setMessage(req.message().trim());
        }
        if (req.kind() != null) {
            a.setKind(req.kind());
        }
        if (req.showOnShowcase() != null) {
            a.setShowOnShowcase(req.showOnShowcase());
        }
        if (req.active() != null) {
            a.setActive(req.active());
        }
        if (Boolean.TRUE.equals(req.clearExpiresAt())) {
            a.setExpiresAt(null);
        } else if (req.expiresInDays() != null) {
            a.setExpiresAt(now.plusDays(req.expiresInDays()));
        }
        a.setUpdatedAt(now);

        Announcement saved = announcements.save(a);
        List<AnnouncementRecipient> list = recipients.findByAnnouncementIdOrderByIdAsc(saved.getId());
        return toSummary(saved, countList(list));
    }

    @Transactional
    public AnnouncementRecipientResponse updateRecipientStatus(CustomUserDetails user,
                                                               Long announcementId,
                                                               Long recipientId,
                                                               UpdateRecipientStatusRequest req) {
        AnnouncementRecipient r = recipients
                .findByIdAndAnnouncementIdAndBusinessId(recipientId, announcementId, user.getBusinessId())
                .orElseThrow(() -> new ResourceNotFoundException("Alıcı bulunamadı"));
        r.setStatus(req.status());
        r.setSentAt(req.status() == AnnouncementRecipientStatus.SENT ? LocalDateTime.now(clock) : null);
        AnnouncementRecipient saved = recipients.save(r);
        return toRecipientResponse(saved);
    }

    @Transactional
    public void delete(CustomUserDetails user, Long id) {
        Announcement a = announcements.findByIdAndBusinessId(id, user.getBusinessId())
                .orElseThrow(() -> new ResourceNotFoundException("Duyuru bulunamadı"));
        announcements.delete(a);
    }

    public static PublicAnnouncementResponse toPublic(Announcement a) {
        return new PublicAnnouncementResponse(
                a.getId(),
                a.getTitle(),
                a.getMessage(),
                a.getKind(),
                a.getExpiresAt(),
                a.getCreatedAt()
        );
    }

    private List<CustomerDirectoryItemResponse> validCustomers(CustomUserDetails user) {
        return customerService.directory(user, null, null, null).stream()
                .filter(c -> c.phone() != null && !c.phone().isBlank() && !"0000000000".equals(c.phone()))
                .filter(c -> !DataRetentionJob.ANONYMOUS.equals(c.name()))
                .toList();
    }

    private static boolean matchesAudience(CustomerDirectoryItemResponse c, AnnouncementAudience audience) {
        return switch (audience) {
            case ALL -> true;
            case UPCOMING -> c.nextAppointmentId() != null;
            case OVERDUE -> c.overdueDays() != null && c.overdueDays() >= 1;
            case REGULAR -> c.completedCount() >= 2;
            case SHOWCASE_ONLY -> false;
        };
    }

    private Map<Long, long[]> loadCounts(Long businessId) {
        Map<Long, long[]> map = new HashMap<>();
        for (Object[] row : recipients.countByAnnouncementAndStatus(businessId)) {
            Long annId = ((Number) row[0]).longValue();
            AnnouncementRecipientStatus st = (AnnouncementRecipientStatus) row[1];
            long cnt = ((Number) row[2]).longValue();
            long[] arr = map.computeIfAbsent(annId, k -> new long[3]);
            if (st == AnnouncementRecipientStatus.SENT) arr[0] += cnt;
            else if (st == AnnouncementRecipientStatus.SKIPPED) arr[1] += cnt;
            else arr[2] += cnt;
        }
        return map;
    }

    private static long[] countList(List<AnnouncementRecipient> list) {
        long[] arr = new long[3];
        for (AnnouncementRecipient r : list) {
            if (r.getStatus() == AnnouncementRecipientStatus.SENT) arr[0]++;
            else if (r.getStatus() == AnnouncementRecipientStatus.SKIPPED) arr[1]++;
            else arr[2]++;
        }
        return arr;
    }

    private AnnouncementDetailResponse toDetail(Announcement a, List<AnnouncementRecipient> list) {
        AnnouncementResponse summary = toSummary(a, countList(list));
        String bookingUrl = dtoMapper.publicUrl(a.getBusiness().getSlug());
        List<AnnouncementRecipientResponse> items = list.stream().map(AnnouncementService::toRecipientResponse).toList();
        return new AnnouncementDetailResponse(summary, bookingUrl, items);
    }

    private static AnnouncementResponse toSummary(Announcement a, long[] counts) {
        long sent = counts[0];
        long skipped = counts[1];
        long pending = counts[2];
        long total = sent + skipped + pending;
        return new AnnouncementResponse(
                a.getId(),
                a.getTitle(),
                a.getMessage(),
                a.getKind(),
                a.getAudience(),
                a.isShowOnShowcase(),
                a.isActive(),
                a.getExpiresAt(),
                a.getCreatedByName(),
                a.getCreatedAt(),
                total,
                sent,
                skipped,
                pending
        );
    }

    private static AnnouncementRecipientResponse toRecipientResponse(AnnouncementRecipient r) {
        return new AnnouncementRecipientResponse(
                r.getId(),
                r.getCustomerName(),
                r.getCustomerPhone(),
                r.getStatus(),
                r.getSentAt()
        );
    }
}
