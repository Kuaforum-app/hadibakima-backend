package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.entity.AppointmentReview;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.SaloonService;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus;
import com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException;
import com.bunyaminbanazili.berberrandevusistemi.exception.ConflictException;
import com.bunyaminbanazili.berberrandevusistemi.exception.ResourceNotFoundException;
import com.bunyaminbanazili.berberrandevusistemi.repository.AppointmentRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.AppointmentReviewRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessRepository;
import com.bunyaminbanazili.berberrandevusistemi.request.CreateReviewRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.ReplyReviewRequest;
import com.bunyaminbanazili.berberrandevusistemi.response.BusinessReviewsResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.ReviewResponse;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/** Doğrulanmış randevu sonrası müşteri değerlendirmeleri (1–5 yıldız, maskelenmiş ad, işletme yanıtı). */
@Service
public class ReviewService {

    private static final Locale TR = Locale.forLanguageTag("tr-TR");
    private static final int MANAGE_LINK_DAYS_AFTER_END = 30;

    private final AppointmentReviewRepository reviews;
    private final AppointmentRepository appointments;
    private final BusinessRepository businesses;
    private final Clock clock;
    private final boolean enabled;

    public ReviewService(AppointmentReviewRepository reviews, AppointmentRepository appointments,
                         BusinessRepository businesses, Clock clock,
                         @Value("${app.reviews.enabled:false}") boolean enabled) {
        this.reviews = reviews;
        this.appointments = appointments;
        this.businesses = businesses;
        this.clock = clock;
        this.enabled = enabled;
    }

    @Transactional
    public ReviewResponse createForToken(String token, CreateReviewRequest req) {
        if (!enabled) {
            throw new ResourceNotFoundException("Değerlendirme özelliği şu an kapalı");
        }
        Appointment appt = appointments.findByManageTokenForUpdate(token)
                .orElseThrow(() -> new ResourceNotFoundException("Randevu bulunamadı"));
        LocalDateTime now = LocalDateTime.now(clock);
        if (appt.getEndTime() != null && now.isAfter(appt.getEndTime().plusDays(MANAGE_LINK_DAYS_AFTER_END))) {
            throw new ResourceNotFoundException("Bu randevu linkinin süresi doldu");
        }
        if (appt.getStatus() != AppointmentStatus.COMPLETED) {
            throw new BadRequestException("Yalnız tamamlanan randevular değerlendirilebilir");
        }
        if (reviews.findByAppointmentId(appt.getId()).isPresent()) {
            throw new ConflictException("Bu randevu zaten değerlendirilmiş");
        }

        AppointmentReview r = new AppointmentReview();
        r.setBusiness(appt.getBusiness());
        r.setAppointment(appt);
        if (appt.getStaff() != null) {
            r.setStaffId(appt.getStaff().getId());
            r.setStaffName(appt.getStaff().getFullName());
        }
        r.setCustomerDisplayName(maskCustomerName(appt.getCustomerName()));
        String svc = appt.getServices().stream()
                .map(SaloonService::getName)
                .filter(n -> n != null && !n.isBlank())
                .collect(Collectors.joining(", "));
        if (svc.length() > 200) svc = svc.substring(0, 200);
        r.setServiceSummary(svc.isEmpty() ? null : svc);
        r.setRating(req.rating());
        r.setComment(trimOrNull(req.comment()));
        r.setCreatedAt(now);

        return toResponse(reviews.save(r));
    }

    @Transactional(readOnly = true)
    public BusinessReviewsResponse publicBySlug(String slug, int limit) {
        Business b = businesses.findBySlug(slug)
                .filter(x -> x.isActive() && x.isPublished())
                .orElseThrow(() -> new ResourceNotFoundException("İşletme bulunamadı"));
        if (!enabled) {
            return new BusinessReviewsResponse(null, 0, List.of(0L, 0L, 0L, 0L, 0L), List.of());
        }
        int cap = Math.max(1, Math.min(limit, 50));
        return summarize(reviews.findByBusinessIdOrderByCreatedAtDescIdDesc(b.getId()), cap);
    }

    @Transactional(readOnly = true)
    public BusinessReviewsResponse panelList(CustomUserDetails user) {
        return summarize(reviews.findByBusinessIdOrderByCreatedAtDescIdDesc(user.getBusinessId()), 100);
    }

    @Transactional
    public ReviewResponse reply(CustomUserDetails user, Long id, ReplyReviewRequest req) {
        AppointmentReview r = reviews.findByIdAndBusinessId(id, user.getBusinessId())
                .orElseThrow(() -> new ResourceNotFoundException("Değerlendirme bulunamadı"));
        String clean = trimOrNull(req.reply());
        r.setOwnerReply(clean);
        r.setOwnerRepliedAt(clean == null ? null : LocalDateTime.now(clock));
        return toResponse(reviews.save(r));
    }

    public static ReviewResponse toResponse(AppointmentReview r) {
        return new ReviewResponse(
                r.getId(),
                r.getRating(),
                r.getComment(),
                r.getCustomerDisplayName(),
                r.getStaffName(),
                r.getServiceSummary(),
                r.getOwnerReply(),
                r.getOwnerRepliedAt(),
                r.getCreatedAt()
        );
    }

    /** KVKK uyumlu halka açık ad: "Selin Yılmaz" → "Selin Y.", tek kelimeyse aynen, boşsa "Müşteri". */
    public static String maskCustomerName(String raw) {
        if (raw == null) return "Müşteri";
        String clean = raw.trim().replaceAll("\\s+", " ");
        if (clean.isEmpty()) return "Müşteri";
        String[] parts = clean.split(" ");
        if (parts.length == 1) {
            return parts[0].length() > 40 ? parts[0].substring(0, 40) : parts[0];
        }
        String first = parts[0];
        String last = parts[parts.length - 1];
        String initial = last.substring(0, 1).toUpperCase(TR);
        String masked = first + " " + initial + ".";
        return masked.length() > 80 ? masked.substring(0, 80) : masked;
    }

    private static BusinessReviewsResponse summarize(List<AppointmentReview> all, int limit) {
        long[] dist = new long[5];
        long sum = 0;
        for (AppointmentReview r : all) {
            int star = r.getRating();
            if (star >= 1 && star <= 5) {
                dist[star - 1]++;
                sum += star;
            }
        }
        long count = all.size();
        Double avg = count == 0 ? null : Math.round((sum * 10.0) / count) / 10.0;
        List<ReviewResponse> slice = all.stream().limit(limit).map(ReviewService::toResponse).toList();
        return new BusinessReviewsResponse(
                avg,
                count,
                List.of(dist[0], dist[1], dist[2], dist[3], dist[4]),
                slice
        );
    }

    private static String trimOrNull(String s) {
        if (s == null) return null;
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}
