package com.bunyaminbanazili.berberrandevusistemi.controller;

import com.bunyaminbanazili.berberrandevusistemi.ratelimit.RateLimitFilter;
import com.bunyaminbanazili.berberrandevusistemi.request.CreateReviewRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.CustomerRescheduleRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.PublicBookingRequest;
import com.bunyaminbanazili.berberrandevusistemi.response.BusinessReviewsResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.DayAvailabilityResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.PublicAppointmentResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.PublicBusinessListItem;
import com.bunyaminbanazili.berberrandevusistemi.response.PublicBusinessResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.ReviewResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.SlotResponse;
import com.bunyaminbanazili.berberrandevusistemi.service.AppointmentService;
import com.bunyaminbanazili.berberrandevusistemi.service.DirectoryService;
import com.bunyaminbanazili.berberrandevusistemi.service.ReviewService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/**
 * Müşteri PWA'sı (giriş yok). QR kod -> {publicBaseUrl}/b/{slug} sayfası bu adresleri kullanır.
 * Akış: işletmeyi getir -> hizmet seç -> berber seç (veya fark etmez) -> gün seç -> saat seç -> ad/telefon -> randevu.
 */
@RestController
@RequestMapping("/api/public")
public class PublicController {

    private final AppointmentService appointmentService;
    private final DirectoryService directoryService;
    private final ReviewService reviewService;

    public PublicController(AppointmentService appointmentService, DirectoryService directoryService,
                            ReviewService reviewService) {
        this.appointmentService = appointmentService;
        this.directoryService = directoryService;
        this.reviewService = reviewService;
    }

    /** Web ana sayfasındaki işletme listesi (T8). */
    @GetMapping("/businesses")
    public List<PublicBusinessListItem> businesses() {
        return directoryService.list();
    }

    @GetMapping("/businesses/{slug}")
    public PublicBusinessResponse business(@PathVariable String slug) {
        return appointmentService.getPublicBusiness(slug);
    }

    /** Örn: /availability?date=2026-11-05&serviceIds=1,2&staffId=3 (staffId yoksa "fark etmez"). */
    @GetMapping("/businesses/{slug}/availability")
    public List<SlotResponse> slots(@PathVariable String slug,
                                    @RequestParam List<Long> serviceIds,
                                    @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                    @RequestParam(required = false) Long staffId) {
        return appointmentService.getPublicSlots(slug, staffId, serviceIds, date);
    }

    /** Takvimde hangi günler dolu/boş: /availability/days?serviceIds=1&days=14 */
    @GetMapping("/businesses/{slug}/availability/days")
    public List<DayAvailabilityResponse> days(@PathVariable String slug,
                                              @RequestParam List<Long> serviceIds,
                                              @RequestParam(required = false) Long staffId,
                                              @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                              @RequestParam(defaultValue = "14") int days) {
        return appointmentService.getPublicDays(slug, staffId, serviceIds, from, days);
    }

    @PostMapping("/businesses/{slug}/appointments")
    @ResponseStatus(HttpStatus.CREATED)
    public PublicAppointmentResponse book(@PathVariable String slug, @Valid @RequestBody PublicBookingRequest request,
                                          HttpServletRequest http) {
        return appointmentService.createPublic(slug, request, RateLimitFilter.clientKey(http.getRemoteAddr()));
    }

    /** Müşterinin randevu linki: {publicBaseUrl}/r/{token} sayfası bunu çağırır. */
    @GetMapping("/appointments/{token}")
    public PublicAppointmentResponse appointment(@PathVariable String token) {
        return appointmentService.getByToken(token);
    }

    @PostMapping("/appointments/{token}/cancel")
    public PublicAppointmentResponse cancel(@PathVariable String token) {
        return appointmentService.cancelByToken(token);
    }

    /** Müşteri önerilen yeni saati kabul eder. */
    @PostMapping("/appointments/{token}/proposal/accept")
    public PublicAppointmentResponse acceptProposal(@PathVariable String token) {
        return appointmentService.acceptProposal(token);
    }

    /** Müşteri önerilen yeni saati reddeder, eski saatte kalır. */
    @PostMapping("/appointments/{token}/proposal/decline")
    public PublicAppointmentResponse declineProposal(@PathVariable String token) {
        return appointmentService.declineProposal(token);
    }

    /** Müşteri kendi istediği boş bir saati seçer (işletme oneri yaptiysa). */
    @PostMapping("/appointments/{token}/reschedule")
    public PublicAppointmentResponse customerReschedule(@PathVariable String token, @Valid @RequestBody CustomerRescheduleRequest request) {
        return appointmentService.customerReschedule(token, request.startTime());
    }

    /** İşletmenin doğrulanmış müşteri değerlendirmeleri. */
    @GetMapping("/businesses/{slug}/reviews")
    public BusinessReviewsResponse businessReviews(@PathVariable String slug,
                                                   @RequestParam(defaultValue = "20") int limit) {
        return reviewService.publicBySlug(slug, limit);
    }

    /** Tamamlanan randevu için doğrulanmış müşteri değerlendirmesi (1–5 yıldız + isteğe bağlı yorum). */
    @PostMapping("/appointments/{token}/review")
    @ResponseStatus(HttpStatus.CREATED)
    public ReviewResponse createReview(@PathVariable String token, @Valid @RequestBody CreateReviewRequest request) {
        return reviewService.createForToken(token, request);
    }
}
