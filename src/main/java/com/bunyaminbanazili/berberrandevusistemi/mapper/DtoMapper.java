package com.bunyaminbanazili.berberrandevusistemi.mapper;

import com.bunyaminbanazili.berberrandevusistemi.notification.whatsapp.WhatsAppProperties;
import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.bunyaminbanazili.berberrandevusistemi.entity.*;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus;
import com.bunyaminbanazili.berberrandevusistemi.enums.SubscriptionPlan;
import com.bunyaminbanazili.berberrandevusistemi.repository.AnnouncementRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.AppointmentReviewRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.MediaTagRepository;
import com.bunyaminbanazili.berberrandevusistemi.response.*;
import com.bunyaminbanazili.berberrandevusistemi.service.AnnouncementService;
import com.bunyaminbanazili.berberrandevusistemi.service.ReviewService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/** Entity -> cevap nesnesi dönüşümleri. Lazy alanlara eriştiği için transaction içinde çağrılmalı. */
@Component
public class DtoMapper {

    private final AppProperties props;
    private final Clock clock;
    private final MediaTagRepository mediaTagRepository;
    private final AppointmentReviewRepository reviewRepository;
    private final AnnouncementRepository announcementRepository;
    private final WhatsAppProperties whatsapp;
    private final boolean reviewsEnabled;

    public DtoMapper(AppProperties props, Clock clock, MediaTagRepository mediaTagRepository,
                     AppointmentReviewRepository reviewRepository, AnnouncementRepository announcementRepository,
                     WhatsAppProperties whatsapp,
                     @Value("${app.reviews.enabled:false}") boolean reviewsEnabled) {
        this.whatsapp = whatsapp;
        this.props = props;
        this.clock = clock;
        this.mediaTagRepository = mediaTagRepository;
        this.reviewRepository = reviewRepository;
        this.announcementRepository = announcementRepository;
        this.reviewsEnabled = reviewsEnabled;
    }

    public String publicUrl(String slug) {
        String base = props.publicBaseUrl();
        if (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        return base + "/b/" + slug;
    }

    public ServiceResponse toService(SaloonService s) {
        return new ServiceResponse(s.getId(), s.getName(), s.getDescription(), s.getPrice(),
                s.getDurationMinutes(), s.isActive(), s.getSortOrder(),
                s.getIncludedServiceIds().stream().sorted().toList(), s.getImageUrl());
    }

    private List<Long> activeServiceIds(Staff staff) {
        return staff.getServices().stream()
                .filter(SaloonService::isActive)
                .map(SaloonService::getId)
                .sorted()
                .toList();
    }

    public StaffPublicResponse toStaffPublic(Staff s) {
        return toStaffPublic(s, tags(s.getBusiness().getId()));
    }

    public StaffPublicResponse toStaffPublic(Staff s, Map<String, MediaTag> tags) {
        List<Long> activeServiceIds = activeServiceIds(s);
        return new StaffPublicResponse(s.getId(), s.getFullName(), s.getTitle(), s.getBio(), s.getAvatarUrl(),
                s.getExperienceYears(), new ArrayList<>(s.getCertificates()), new ArrayList<>(s.getPortfolioImages()),
                items(s.getPortfolioImages(), tags, activeServiceIds::contains),
                activeServiceIds);
    }

    public PublicBusinessResponse toPublicBusiness(Business b, List<SaloonService> services, List<Staff> staff) {
        LocalDate today = LocalDate.now(clock);
        Map<String, MediaTag> tagMap = tags(b.getId());
        List<Long> publicServiceIds = services.stream().map(SaloonService::getId).toList();
        Double averageRating = null;
        long reviewCount = 0;
        if (reviewsEnabled) {
            List<Object[]> ratingRows = reviewRepository.summarizeByBusinessId(b.getId());
            if (!ratingRows.isEmpty()) {
                Object[] row = ratingRows.get(0);
                if (row[1] instanceof Number cnt) reviewCount = cnt.longValue();
                if (reviewCount > 0 && row[0] instanceof Number avg) {
                    averageRating = Math.round(avg.doubleValue() * 10.0) / 10.0;
                }
            }
        }
        List<PublicAnnouncementResponse> announcements = announcementRepository
                .findActiveForShowcase(b.getId(), LocalDateTime.now(clock)).stream()
                .limit(3)
                .map(AnnouncementService::toPublic)
                .toList();
        return new PublicBusinessResponse(b.getName(), b.getSlug(), b.getPhoneNumber(), b.getAddress(), b.getBio(),
                b.getAvatarUrl(), b.getCoverImageUrl(), b.getCoverColor(), b.getInstagramUrl(),
                b.getLatitude(), b.getLongitude(), b.getCategory(), b.getAudience(),
                new ArrayList<>(b.getGalleryImages()), items(b.getGalleryImages(), tagMap, publicServiceIds::contains),
                new ArrayList<>(b.getVideos()), items(b.getVideos(), tagMap, publicServiceIds::contains),
                b.getWorkStartTime(), b.getWorkEndTime(), effectiveClosedDays(b, staff),
                b.isOpenForBooking(today),
                services.stream().map(this::toService).toList(),
                staff.stream().map(st -> toStaffPublic(st, tagMap)).toList(),
                whatsapp.active() && b.getPlan().isWhatsappAllowed(),
                averageRating, reviewCount, announcements);
    }

    /** Müşteri sayfası: işletmenin kapalı günleri + bütün aktif personelin izinli olduğu günler (o gün kimse çalışmaz). Personel yoksa yalnız işletme günleri. */
    static Set<Integer> effectiveClosedDays(Business b, List<Staff> staff) {
        Set<Integer> result = new HashSet<>(b.getClosedDays());
        if (staff != null && !staff.isEmpty()) {
            for (int gun = 1; gun <= 7; gun++) {
                final int g = gun;
                if (staff.stream().allMatch(s -> s.getOffDays().contains(g))) {
                    result.add(g);
                }
            }
        }
        return result;
    }

    public BusinessResponse toBusiness(Business b) {
        LocalDate today = LocalDate.now(clock);
        Long days = b.getSubscriptionEndsAt() == null ? null : ChronoUnit.DAYS.between(today, b.getSubscriptionEndsAt());
        Map<String, MediaTag> tagMap = tags(b.getId());
        SubscriptionPlan plan = b.getPlan();
        return new BusinessResponse(b.getId(), b.getName(), b.getSlug(), publicUrl(b.getSlug()),
                b.getPhoneNumber(), b.getAddress(), b.getBio(), b.getAvatarUrl(), b.getCoverImageUrl(),
                b.getCoverColor(), b.getInstagramUrl(), b.getLatitude(), b.getLongitude(),
                b.getCategory(), b.getAudience(),
                new ArrayList<>(b.getGalleryImages()), items(b.getGalleryImages(), tagMap, id -> true),
                new ArrayList<>(b.getVideos()), items(b.getVideos(), tagMap, id -> true),
                b.getWorkStartTime(), b.getWorkEndTime(), new HashSet<>(b.getClosedDays()),
                b.isActive(), b.getSubscriptionEndsAt(), b.isOpenForBooking(today), b.isTrial(),
                plan, plan.getMaxStaff(), plan.isVideoAllowed(), plan.isStatsAllowed(), plan.isVoiceAllowed(),
                days, b.isPublished(), whatsapp.active(), plan.isWhatsappAllowed(), b.getReminderNote());
    }

    public StaffProfileResponse toStaffProfile(Staff s) {
        return toStaffProfile(s, tags(s.getBusiness().getId()));
    }

    public StaffProfileResponse toStaffProfile(Staff s, Map<String, MediaTag> tagMap) {
        Business b = s.getBusiness();
        SubscriptionPlan plan = b.getPlan();
        var summary = new StaffProfileResponse.BusinessSummary(b.getId(), b.getName(), b.getSlug(),
                publicUrl(b.getSlug()), b.getSubscriptionEndsAt(), b.isOpenForBooking(LocalDate.now(clock)),
                b.getWorkStartTime(), b.getWorkEndTime(),
                plan, plan.getMaxStaff(), plan.isVideoAllowed(), plan.isStatsAllowed(), plan.isVoiceAllowed(),
                plan.isWhatsappAllowed(), whatsapp.active(),
                b.getLatitude(), b.getLongitude(), b.getReminderNote());
        return new StaffProfileResponse(s.getId(), s.getFullName(), s.getEmail(), s.getPhoneNumber(),
                s.getRole().name(), s.getTitle(), s.getBio(), s.getAvatarUrl(), s.getExperienceYears(),
                new ArrayList<>(s.getCertificates()), new ArrayList<>(s.getPortfolioImages()),
                items(s.getPortfolioImages(), tagMap, id -> true),
                s.getWorkStartTime(), s.getWorkEndTime(), new HashSet<>(s.getOffDays()),
                activeServiceIds(s), s.isActive(), s.getSortOrder(), summary);
    }

    public AppointmentResponse toAppointment(Appointment a) {
        List<AppointmentResponse.ServiceBrief> services = a.getServices().stream()
                .sorted(Comparator.comparing(SaloonService::getSortOrder).thenComparing(SaloonService::getId))
                .map(s -> new AppointmentResponse.ServiceBrief(s.getId(), s.getName(), s.getPrice(), s.getDurationMinutes()))
                .toList();
        return new AppointmentResponse(a.getId(), a.getStaff().getId(), a.getStaff().getFullName(),
                a.getCustomerName(), a.getCustomerPhone(), services, a.getStartTime(), a.getEndTime(),
                a.getDurationMinutes(), suggestedDuration(a.getServices()), a.getTotalPrice(), a.getStatus(),
                a.getSource(), a.getNote(), a.getRejectReason(), a.getCreatedAt(), a.isStaffAssigned(),
                a.getCustomerRemindedAt(),
                a.getProposedStartTime(),
                a.getProposedEndTime(),
                a.getProposedStaff() != null ? a.getProposedStaff().getId() : null,
                a.getProposedStaff() != null ? a.getProposedStaff().getFullName() : null,
                a.getProposalExpiresAt(),
                manageUrl(a),
                a.getCustomerReplyFor() != null && a.getCustomerReplyFor().equals(a.getStartTime()) ? a.getCustomerReply() : null);
    }

    /** Müşterinin randevu linki; token yoksa null. */
    public String manageUrl(Appointment a) {
        if (a.getManageToken() == null) return null;
        String base = props.publicBaseUrl() == null ? "" : props.publicBaseUrl().replaceAll("/+$", "");
        return base + "/r/" + a.getManageToken();
    }

    /** Hizmetlerin tahmini süreleri toplamı, 30'un katına yukarı yuvarlanır (en az 30). */
    public static int suggestedDuration(List<SaloonService> services) {
        int sum = services.stream().mapToInt(s -> s.getDurationMinutes() == null ? 0 : s.getDurationMinutes()).sum();
        int rounded = (int) Math.ceil(sum / 30.0) * 30;
        return Math.max(30, rounded);
    }

    public PublicAppointmentResponse toPublicAppointment(Appointment a, boolean cancellable) {
        Business b = a.getBusiness();
        ReviewResponse review = reviewsEnabled && a.getStatus() == AppointmentStatus.COMPLETED && a.getId() != null
                ? reviewRepository.findByAppointmentId(a.getId()).map(ReviewService::toResponse).orElse(null)
                : null;
        PublicAnnouncementResponse activeAnnouncement =
                (a.getStatus() == AppointmentStatus.PENDING || a.getStatus() == AppointmentStatus.CONFIRMED)
                        ? announcementRepository.findActiveForShowcase(b.getId(), LocalDateTime.now(clock)).stream()
                                .findFirst()
                                .map(AnnouncementService::toPublic)
                                .orElse(null)
                        : null;
        return new PublicAppointmentResponse(a.getManageToken(), b.getName(), b.getSlug(), b.getAddress(),
                b.getPhoneNumber(), a.isStaffAssigned() ? a.getStaff().getFullName() : null,
                a.getServices().stream().map(SaloonService::getName).toList(),
                a.getStartTime(), a.getEndTime(), a.getTotalPrice(), a.getStatus(), a.getRejectReason(), cancellable,
                a.isStaffAssigned(),
                a.getServices().stream().map(SaloonService::getId).toList(),
                a.isStaffAssigned() ? a.getStaff().getId() : null,
                com.bunyaminbanazili.berberrandevusistemi.util.RebookLink.path(a),
                b.getLatitude(), b.getLongitude(),
                a.getProposedStartTime(),
                a.getProposedEndTime(),
                a.getProposedStaff() != null ? a.getProposedStaff().getFullName() : null,
                a.getProposalExpiresAt(),
                review,
                activeAnnouncement);
    }

    public TimeBlockResponse toTimeBlock(TimeBlock t) {
        return toTimeBlock(t, 0);
    }

    /** @param affectedAppointments force ile kapatıldıysa aralıkta kalan randevu sayısı */
    public TimeBlockResponse toTimeBlock(TimeBlock t, int affectedAppointments) {
        return new TimeBlockResponse(t.getId(), t.getStaff().getId(), t.getStaff().getFullName(),
                t.getStartTime(), t.getEndTime(), t.getReason(), affectedAppointments);
    }

    /** İşletmenin tüm medya etiketleri tek sorguda; liste dönüşümlerinde bir kez alınıp paylaşılır. */
    public Map<String, MediaTag> tags(Long businessId) {
        List<MediaTag> list = mediaTagRepository.findByBusinessId(businessId);
        Map<String, MediaTag> map = new HashMap<>(list.size());
        for (MediaTag tag : list) {
            map.put(tag.getUrl(), tag);
        }
        return map;
    }

    private List<MediaItemResponse> items(List<String> urls, Map<String, MediaTag> tags, Predicate<Long> serviceVisible) {
        List<MediaItemResponse> result = new ArrayList<>(urls.size());
        for (String url : urls) {
            MediaTag tag = tags.get(url);
            if (tag == null) {
                result.add(new MediaItemResponse(url, null, null));
            } else {
                Long serviceId = tag.getServiceId();
                if (serviceId != null && !serviceVisible.test(serviceId)) {
                    serviceId = null;
                }
                result.add(new MediaItemResponse(url, serviceId, tag.getCaption()));
            }
        }
        return result;
    }
}
