package com.bunyaminbanazili.berberrandevusistemi.controller;

import com.bunyaminbanazili.berberrandevusistemi.request.CreateAnnouncementRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.CreateCashEntryRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.CreateInviteRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.CreateStaffRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.MediaTagRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.ReplyReviewRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.ServiceRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.UpdateAnnouncementRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.UpdateBusinessRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.UpdateCashEntryRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.UpdateRecipientStatusRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.UpdateStaffRequest;
import com.bunyaminbanazili.berberrandevusistemi.response.AnnouncementDetailResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.AnnouncementRecipientResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.AnnouncementResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.AudiencePreviewResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.BusinessResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.CashEntryResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.CashSummaryResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.DashboardResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.InviteResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.ReviewResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.ServiceResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.StaffProfileResponse;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import com.bunyaminbanazili.berberrandevusistemi.service.AnnouncementService;
import com.bunyaminbanazili.berberrandevusistemi.service.BusinessService;
import com.bunyaminbanazili.berberrandevusistemi.service.CashLedgerService;
import com.bunyaminbanazili.berberrandevusistemi.service.CatalogService;
import com.bunyaminbanazili.berberrandevusistemi.service.DashboardService;
import com.bunyaminbanazili.berberrandevusistemi.service.InviteService;
import com.bunyaminbanazili.berberrandevusistemi.service.MediaTagService;
import com.bunyaminbanazili.berberrandevusistemi.service.ReviewService;
import com.bunyaminbanazili.berberrandevusistemi.service.StaffService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.util.List;

/** İşletme sahibine özel: işletme profili, QR, hizmetler, çalışanlar, işletme geneli tablo. */
@RestController
@RequestMapping("/api/owner")
public class OwnerController {

    private final BusinessService businessService;
    private final CatalogService catalogService;
    private final StaffService staffService;
    private final DashboardService dashboardService;
    private final InviteService inviteService;
    private final MediaTagService mediaTagService;
    private final CashLedgerService cashLedgerService;
    private final ReviewService reviewService;
    private final AnnouncementService announcementService;

    public OwnerController(BusinessService businessService, CatalogService catalogService,
                           StaffService staffService, DashboardService dashboardService,
                           InviteService inviteService, MediaTagService mediaTagService,
                           CashLedgerService cashLedgerService, ReviewService reviewService,
                           AnnouncementService announcementService) {
        this.inviteService = inviteService;
        this.businessService = businessService;
        this.catalogService = catalogService;
        this.staffService = staffService;
        this.dashboardService = dashboardService;
        this.mediaTagService = mediaTagService;
        this.cashLedgerService = cashLedgerService;
        this.reviewService = reviewService;
        this.announcementService = announcementService;
    }

    // ---------- İşletme ----------

    @GetMapping("/business")
    public BusinessResponse business(@AuthenticationPrincipal CustomUserDetails user) {
        return businessService.get(user);
    }

    @PutMapping("/business")
    public BusinessResponse updateBusiness(@AuthenticationPrincipal CustomUserDetails user,
                                           @Valid @RequestBody UpdateBusinessRequest request) {
        return businessService.update(user, request);
    }

    /** Profil tamamlama kartını kapat (hesapta saklanır, diğer cihazlarda da kapalı görünür). */
    @PostMapping("/profile-hint/dismiss")
    public ResponseEntity<Void> dismissProfileHint(@AuthenticationPrincipal CustomUserDetails user) {
        businessService.dismissProfileHint(user);
        return ResponseEntity.noContent().build();
    }

    /** Profil fotoğrafı/videosu yükle (çoklu, alan adı "files"): fotoğraflar galeriye, videolar videolara eklenir. */
    @PostMapping("/business/media")
    public BusinessResponse addMedia(@AuthenticationPrincipal CustomUserDetails user,
                                     @RequestParam("files") List<MultipartFile> files) {
        return businessService.addMedia(user, files);
    }

    @DeleteMapping("/business/media")
    public BusinessResponse removeMedia(@AuthenticationPrincipal CustomUserDetails user, @RequestParam String url) {
        return businessService.removeMedia(user, url);
    }

    /** Galerideki veya videolardaki bir medyaya hizmet etiketi ve başlık ekler/günceller/siler. */
    @PutMapping("/business/media/tag")
    public BusinessResponse tagMedia(@AuthenticationPrincipal CustomUserDetails user,
                                     @Valid @RequestBody MediaTagRequest r) {
        return mediaTagService.tagBusinessMedia(user, r);
    }

    /** Dükkana asılacak / Instagram'a konacak QR kod (PNG). */
    @GetMapping(value = "/qr", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> qr(@AuthenticationPrincipal CustomUserDetails user,
                                     @RequestParam(defaultValue = "1024") int size) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"randevu-qr.png\"")
                .contentType(MediaType.IMAGE_PNG)
                .body(businessService.qrPng(user, size));
    }

    @GetMapping("/dashboard")
    public DashboardResponse dashboard(@AuthenticationPrincipal CustomUserDetails user,
                                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return dashboardService.forBusiness(user, date);
    }

    // ---------- Hizmetler ----------

    @GetMapping("/services")
    public List<ServiceResponse> services(@AuthenticationPrincipal CustomUserDetails user) {
        return catalogService.list(user, true);
    }

    @PostMapping("/services")
    @ResponseStatus(HttpStatus.CREATED)
    public ServiceResponse createService(@AuthenticationPrincipal CustomUserDetails user,
                                         @Valid @RequestBody ServiceRequest request) {
        return catalogService.create(user, request);
    }

    @PutMapping("/services/{id}")
    public ServiceResponse updateService(@AuthenticationPrincipal CustomUserDetails user, @PathVariable Long id,
                                         @Valid @RequestBody ServiceRequest request) {
        return catalogService.update(user, id, request);
    }

    @DeleteMapping("/services/{id}")
    public ResponseEntity<Void> deleteService(@AuthenticationPrincipal CustomUserDetails user, @PathVariable Long id) {
        catalogService.delete(user, id);
        return ResponseEntity.noContent().build();
    }

    // ---------- Çalışanlar ----------

    @GetMapping("/staff")
    public List<StaffProfileResponse> staff(@AuthenticationPrincipal CustomUserDetails user) {
        return staffService.listAll(user);
    }

    @PostMapping("/staff")
    @ResponseStatus(HttpStatus.CREATED)
    public StaffProfileResponse createStaff(@AuthenticationPrincipal CustomUserDetails user,
                                            @Valid @RequestBody CreateStaffRequest request) {
        return staffService.create(user, request);
    }

    @PutMapping("/staff/{id}")
    public StaffProfileResponse updateStaff(@AuthenticationPrincipal CustomUserDetails user, @PathVariable Long id,
                                            @Valid @RequestBody UpdateStaffRequest request) {
        return staffService.update(user, id, request);
    }

    // ---------- Çalışan davetleri ----------

    /** Bekleyen (kullanılmamış, süresi dolmamış) davetler. */
    @GetMapping("/invites")
    public List<InviteResponse> invites(@AuthenticationPrincipal CustomUserDetails user) {
        return inviteService.listPending(user);
    }

    @PostMapping("/invites")
    @ResponseStatus(HttpStatus.CREATED)
    public InviteResponse createInvite(@AuthenticationPrincipal CustomUserDetails user,
                                       @Valid @RequestBody(required = false) CreateInviteRequest request) {
        return inviteService.create(user, request == null ? null : request.fullName());
    }

    @DeleteMapping("/invites/{id}")
    public ResponseEntity<Void> cancelInvite(@AuthenticationPrincipal CustomUserDetails user, @PathVariable Long id) {
        inviteService.cancel(user, id);
        return ResponseEntity.noContent().build();
    }

    // ---------- Kasa / Gelir-Gider (V32) ----------

    @GetMapping("/cash")
    public CashSummaryResponse cashSummary(
            @AuthenticationPrincipal CustomUserDetails user,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return cashLedgerService.summary(user, from, to);
    }

    @PostMapping("/cash")
    @ResponseStatus(HttpStatus.CREATED)
    public CashEntryResponse createCashEntry(@AuthenticationPrincipal CustomUserDetails user,
                                             @Valid @RequestBody CreateCashEntryRequest request) {
        return cashLedgerService.create(user, request);
    }

    @PatchMapping("/cash/{id}")
    public CashEntryResponse updateCashEntry(@AuthenticationPrincipal CustomUserDetails user,
                                             @PathVariable Long id,
                                             @Valid @RequestBody UpdateCashEntryRequest request) {
        return cashLedgerService.update(user, id, request);
    }

    @DeleteMapping("/cash/{id}")
    public ResponseEntity<Void> deleteCashEntry(@AuthenticationPrincipal CustomUserDetails user,
                                                @PathVariable Long id) {
        cashLedgerService.delete(user, id);
        return ResponseEntity.noContent().build();
    }

    // ---------- Müşteri Değerlendirmelerine Yanıt (V33) ----------

    @PutMapping("/reviews/{id}/reply")
    public ReviewResponse replyReview(@AuthenticationPrincipal CustomUserDetails user,
                                      @PathVariable Long id,
                                      @Valid @RequestBody ReplyReviewRequest request) {
        return reviewService.reply(user, id, request);
    }

    // ---------- Toplu Duyuru & Müşteri Bildirimleri (V34) ----------

    @GetMapping("/announcements/audience-preview")
    public AudiencePreviewResponse announcementAudiencePreview(@AuthenticationPrincipal CustomUserDetails user) {
        return announcementService.audiencePreview(user);
    }

    @GetMapping("/announcements")
    public List<AnnouncementResponse> announcements(@AuthenticationPrincipal CustomUserDetails user) {
        return announcementService.list(user);
    }

    @GetMapping("/announcements/{id}")
    public AnnouncementDetailResponse announcementDetail(@AuthenticationPrincipal CustomUserDetails user,
                                                         @PathVariable Long id) {
        return announcementService.detail(user, id);
    }

    @PostMapping("/announcements")
    @ResponseStatus(HttpStatus.CREATED)
    public AnnouncementDetailResponse createAnnouncement(@AuthenticationPrincipal CustomUserDetails user,
                                                         @Valid @RequestBody CreateAnnouncementRequest request) {
        return announcementService.create(user, request);
    }

    @PatchMapping("/announcements/{id}")
    public AnnouncementResponse updateAnnouncement(@AuthenticationPrincipal CustomUserDetails user,
                                                   @PathVariable Long id,
                                                   @Valid @RequestBody UpdateAnnouncementRequest request) {
        return announcementService.update(user, id, request);
    }

    @PatchMapping("/announcements/{id}/recipients/{recipientId}")
    public AnnouncementRecipientResponse updateAnnouncementRecipient(
            @AuthenticationPrincipal CustomUserDetails user,
            @PathVariable Long id,
            @PathVariable Long recipientId,
            @Valid @RequestBody UpdateRecipientStatusRequest request) {
        return announcementService.updateRecipientStatus(user, id, recipientId, request);
    }

    @DeleteMapping("/announcements/{id}")
    public ResponseEntity<Void> deleteAnnouncement(@AuthenticationPrincipal CustomUserDetails user,
                                                   @PathVariable Long id) {
        announcementService.delete(user, id);
        return ResponseEntity.noContent().build();
    }
}
