package com.bunyaminbanazili.berberrandevusistemi.controller;

import com.bunyaminbanazili.berberrandevusistemi.notification.DeviceService;
import com.bunyaminbanazili.berberrandevusistemi.request.*;
import com.bunyaminbanazili.berberrandevusistemi.response.*;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import com.bunyaminbanazili.berberrandevusistemi.service.*;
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
import java.time.LocalTime;
import java.util.List;

/**
 * Her berberin (sahip dahil) kendi yönetim tablosu.
 * STAFF sadece kendi takvimini görür/düzenler; OWNER staffId vererek başka berber adına da işlem yapabilir.
 */
@RestController
@RequestMapping("/api/panel")
public class PanelController {

    private final StaffService staffService;
    private final AppointmentService appointmentService;
    private final TimeBlockService timeBlockService;
    private final DashboardService dashboardService;
    private final StatsService statsService;
    private final CatalogService catalogService;
    private final FileStorageService fileStorageService;
    private final DeviceService deviceService;
    private final BusinessService businessService;
    private final AccountDeletionService accountDeletionService;
    private final MediaTagService mediaTagService;
    private final DeletionPreviewService deletionPreviewService;
    private final CustomerService customerService;
    private final SessionPackageService sessionPackageService;
    private final ReviewService reviewService;

    public PanelController(StaffService staffService, AppointmentService appointmentService,
                           TimeBlockService timeBlockService, DashboardService dashboardService,
                           CatalogService catalogService, FileStorageService fileStorageService,
                           DeviceService deviceService, BusinessService businessService,
                           AccountDeletionService accountDeletionService, StatsService statsService,
                           MediaTagService mediaTagService, DeletionPreviewService deletionPreviewService,
                           CustomerService customerService, SessionPackageService sessionPackageService,
                           ReviewService reviewService) {
        this.deletionPreviewService = deletionPreviewService;
        this.customerService = customerService;
        this.sessionPackageService = sessionPackageService;
        this.reviewService = reviewService;
        this.businessService = businessService;
        this.accountDeletionService = accountDeletionService;
        this.staffService = staffService;
        this.appointmentService = appointmentService;
        this.timeBlockService = timeBlockService;
        this.dashboardService = dashboardService;
        this.statsService = statsService;
        this.catalogService = catalogService;
        this.fileStorageService = fileStorageService;
        this.deviceService = deviceService;
        this.mediaTagService = mediaTagService;
    }

    // ---------- QR ----------

    /** İşletmenin randevu sayfasının QR kodu (PNG). Çalışan da müşterisine gösterebilsin diye panelde. */
    @GetMapping(value = "/qr", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> qr(@AuthenticationPrincipal CustomUserDetails user,
                                     @RequestParam(defaultValue = "1024") int size) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"randevu-qr.png\"")
                .contentType(MediaType.IMAGE_PNG)
                .body(businessService.qrPng(user, size));
    }

    // ---------- Bildirim cihazı ----------

    /** Uygulama açılınca telefonun bildirim adresini kaydeder (tekrar çağrılması zararsızdır). */
    @PostMapping("/devices")
    public ResponseEntity<Void> registerDevice(@AuthenticationPrincipal CustomUserDetails user,
                                               @Valid @RequestBody RegisterDeviceRequest request) {
        deviceService.register(user, request.token(), request.platform(), request.installationId());
        return ResponseEntity.noContent().build();
    }

    /** Çıkış yaparken: bu telefona bildirim gitmesin. */
    @DeleteMapping("/devices")
    public ResponseEntity<Void> unregisterDevice(@AuthenticationPrincipal CustomUserDetails user,
                                                 @RequestParam String token) {
        deviceService.unregister(user, token);
        return ResponseEntity.noContent().build();
    }

    // ---------- Profil ----------

    @GetMapping("/me")
    public StaffProfileResponse me(@AuthenticationPrincipal CustomUserDetails user) {
        return staffService.me(user);
    }

    @PutMapping("/me")
    public StaffProfileResponse updateMe(@AuthenticationPrincipal CustomUserDetails user,
                                         @Valid @RequestBody UpdateMyProfileRequest request) {
        return staffService.updateMe(user, request);
    }

    /** Hesap silme ekranı için ön bilgi: silinince müşteriye haber gitmeyen ileri randevu sayısı. */
    @GetMapping("/me/delete-account")
    public DeletionPreviewResponse deletionPreview(@AuthenticationPrincipal CustomUserDetails user) {
        return deletionPreviewService.preview(user);
    }

    /** Hesabı sil (şifreyle onaylanır). Sahipse işletme bütünüyle silinir. */
    @PostMapping("/me/delete-account")
    public ResponseEntity<Void> deleteAccount(@AuthenticationPrincipal CustomUserDetails user,
                                              @Valid @RequestBody DeleteAccountRequest request) {
        accountDeletionService.deleteMyAccount(user, request);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/me/services")
    public StaffProfileResponse updateMyServices(@AuthenticationPrincipal CustomUserDetails user,
                                                 @Valid @RequestBody UpdateMyServicesRequest request) {
        return staffService.updateMyServices(user, request.serviceIds());
    }

    /** Fotoğraf/video yükle; dönen url'yi profil/galeri alanına yazarak kullan. */
    @PostMapping("/uploads")
    public UploadResponse upload(@AuthenticationPrincipal CustomUserDetails user,
                                 @RequestParam("file") MultipartFile file) {
        return fileStorageService.store(user.getBusinessId(), file);
    }

    /** Portfolyoya fotoğraf/video ekle (çoklu, alan adı "files"). Fotoğraflar portfolyoya eklenir. */
    @PostMapping("/me/portfolio")
    public StaffProfileResponse addPortfolio(@AuthenticationPrincipal CustomUserDetails user,
                                             @RequestParam("files") List<MultipartFile> files) {
        return staffService.addPortfolio(user, files);
    }

    @DeleteMapping("/me/portfolio")
    public StaffProfileResponse removePortfolio(@AuthenticationPrincipal CustomUserDetails user,
                                                @RequestParam String url) {
        return staffService.removePortfolio(user, url);
    }

    /** Portfolyo fotoğrafına hizmet etiketi ve başlık ekler/günceller/siler. */
    @PutMapping("/me/portfolio/tag")
    public StaffProfileResponse tagPortfolio(@AuthenticationPrincipal CustomUserDetails user,
                                             @Valid @RequestBody MediaTagRequest r) {
        return mediaTagService.tagMyPortfolio(user, r);
    }

    // ---------- Yönetim tablosu ----------

    @GetMapping("/dashboard")
    public DashboardResponse dashboard(@AuthenticationPrincipal CustomUserDetails user,
                                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return dashboardService.forStaff(user, date);
    }

    /**
     * Geçmiş randevu istatistikleri: /stats?from=2026-06-01&to=2026-11-15&staffId=3
     * Varsayılan aralık son 6 ay. Çalışan yalnız kendi verisini görür.
     */
    @GetMapping("/stats")
    public StatsResponse stats(@AuthenticationPrincipal CustomUserDetails user,
                               @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                               @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                               @RequestParam(required = false) Long staffId) {
        return statsService.stats(user, from, to, staffId);
    }

    /** Takvim görünümü: /appointments?from=2026-11-03&to=2026-11-09 (gün veya hafta). */
    @GetMapping("/appointments")
    public List<AppointmentResponse> appointments(@AuthenticationPrincipal CustomUserDetails user,
                                                  @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                  @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                                  @RequestParam(required = false) Long staffId) {
        return appointmentService.listForPanel(user, staffId, from, to);
    }

    /** Manuel randevu (kendi müşterisi, telefonla arayan, dükkana gelen). */
    @PostMapping("/appointments")
    @ResponseStatus(HttpStatus.CREATED)
    public AppointmentResponse createManual(@AuthenticationPrincipal CustomUserDetails user,
                                            @Valid @RequestBody ManualAppointmentRequest request) {
        return appointmentService.createManual(user, request);
    }

    /** Bekleyen isteği onayla ve süresini belirle. */
    @PatchMapping("/appointments/{id}/approve")
    public AppointmentResponse approve(@AuthenticationPrincipal CustomUserDetails user, @PathVariable Long id,
                                       @Valid @RequestBody ApproveAppointmentRequest request) {
        return appointmentService.approve(user, id, request);
    }

    /** Bekleyen isteği reddet (gövde isteğe bağlı: {"reason": "..."}). */
    @PatchMapping("/appointments/{id}/reject")
    public AppointmentResponse reject(@AuthenticationPrincipal CustomUserDetails user, @PathVariable Long id,
                                      @Valid @RequestBody(required = false) RejectAppointmentRequest request) {
        return appointmentService.reject(user, id, request == null ? null : request.reason());
    }

    @PatchMapping("/appointments/{id}/status")
    public AppointmentResponse updateStatus(@AuthenticationPrincipal CustomUserDetails user, @PathVariable Long id,
                                            @Valid @RequestBody UpdateStatusRequest request) {
        return appointmentService.updateStatus(user, id, request.status());
    }

    /** Müşteriye hatırlatma gönderildi olarak işaretle (gövde yok). */
    @PostMapping("/appointments/{id}/reminded")
    public AppointmentResponse reminded(@AuthenticationPrincipal CustomUserDetails user, @PathVariable Long id) {
        return appointmentService.markCustomerReminded(user, id);
    }

    @PatchMapping("/appointments/{id}/reschedule")
    public AppointmentResponse reschedule(@AuthenticationPrincipal CustomUserDetails user, @PathVariable Long id,
                                          @Valid @RequestBody RescheduleRequest request) {
        return appointmentService.reschedule(user, id, request);
    }

    /** Bekleyen saat önerisini iptal et (berber/sahip). */
    @DeleteMapping("/appointments/{id}/proposal")
    public AppointmentResponse cancelProposal(@AuthenticationPrincipal CustomUserDetails user, @PathVariable Long id) {
        return appointmentService.cancelProposal(user, id);
    }

    /** Manuel ekleme ekranında boş saatleri göstermek için. */
    @GetMapping("/availability")
    public List<LocalTime> availability(@AuthenticationPrincipal CustomUserDetails user,
                                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                        @RequestParam(defaultValue = "30") int durationMinutes,
                                        @RequestParam(required = false) Long staffId) {
        return appointmentService.panelFreeSlots(user, staffId, date, durationMinutes);
    }

    /** Manuel ekleme ekranında gün şeridi: /availability/days?durationMinutes=45&days=14 */
    @GetMapping("/availability/days")
    public List<DayAvailabilityResponse> availabilityDays(@AuthenticationPrincipal CustomUserDetails user,
                                                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                          @RequestParam(defaultValue = "14") int days,
                                                          @RequestParam(defaultValue = "30") int durationMinutes,
                                                          @RequestParam(required = false) Long staffId) {
        return appointmentService.panelFreeDays(user, staffId, from, days, durationMinutes);
    }

    /** Daha önce gelmiş müşterilerden öneri (ad veya telefonla arama). */
    @GetMapping("/customers")
    public List<CustomerSummaryResponse> customers(@AuthenticationPrincipal CustomUserDetails user,
                                                   @RequestParam(required = false) String q) {
        return appointmentService.searchCustomers(user, q);
    }

    /** Müşteri kayıtları ve analizi listesi. */
    @GetMapping("/customers/directory")
    public List<CustomerDirectoryItemResponse> customerDirectory(@AuthenticationPrincipal CustomUserDetails user,
                                                                 @RequestParam(required = false) String q,
                                                                 @RequestParam(required = false) String filter,
                                                                 @RequestParam(required = false) Long staffId) {
        return customerService.directory(user, q, filter, staffId);
    }

    /** Tek müşterinin analizi, notu ve son 20 randevusu. */
    @GetMapping("/customers/detail")
    public CustomerDetailResponse customerDetail(@AuthenticationPrincipal CustomUserDetails user,
                                                 @RequestParam String phone) {
        return customerService.detail(user, phone);
    }

    /** Müşteri kaydı ve notu ekle/güncelle. */
    @PutMapping("/customers")
    public CustomerDirectoryItemResponse upsertCustomer(@AuthenticationPrincipal CustomUserDetails user,
                                                        @Valid @RequestBody UpsertCustomerRequest request) {
        return customerService.upsert(user, request);
    }

    /** Kayıtlı müşteri kaydını/notunu sil (yalnız sahip; geçmiş randevulara dokunmaz). */
    @DeleteMapping("/customers")
    public ResponseEntity<Void> deleteCustomer(@AuthenticationPrincipal CustomUserDetails user,
                                               @RequestParam String phone) {
        customerService.delete(user, phone);
        return ResponseEntity.noContent().build();
    }

    /** Müşterilerin bıraktığı doğrulanmış değerlendirmeler (özet + liste). */
    @GetMapping("/reviews")
    public BusinessReviewsResponse reviews(@AuthenticationPrincipal CustomUserDetails user) {
        return reviewService.panelList(user);
    }

    // ---------- Seans / paket takibi ----------

    /** İşletmenin seans paketleri (isteğe bağlı durum, müşteri telefonu ya da arama). */
    @GetMapping("/packages")
    public List<SessionPackageResponse> sessionPackages(@AuthenticationPrincipal CustomUserDetails user,
                                                        @RequestParam(required = false) String status,
                                                        @RequestParam(required = false) String phone,
                                                        @RequestParam(required = false) String q) {
        return sessionPackageService.list(user, status, phone, q);
    }

    /** Tek seans paketinin özeti ve seans kullanım geçmişi. */
    @GetMapping("/packages/{id}")
    public SessionPackageDetailResponse sessionPackageDetail(@AuthenticationPrincipal CustomUserDetails user,
                                                             @PathVariable Long id) {
        return sessionPackageService.detail(user, id);
    }

    /** Yeni seans paketi tanımla (ör. 8 seans lazer epilasyon). */
    @PostMapping("/packages")
    @ResponseStatus(HttpStatus.CREATED)
    public SessionPackageResponse createSessionPackage(@AuthenticationPrincipal CustomUserDetails user,
                                                       @Valid @RequestBody CreateSessionPackageRequest request) {
        return sessionPackageService.create(user, request);
    }

    /** Seans paketini güncelle (tutar, ödenen, toplam seans, durum, not). */
    @PatchMapping("/packages/{id}")
    public SessionPackageResponse updateSessionPackage(@AuthenticationPrincipal CustomUserDetails user,
                                                       @PathVariable Long id,
                                                       @Valid @RequestBody UpdateSessionPackageRequest request) {
        return sessionPackageService.update(user, id, request);
    }

    /** Paketten 1 seans düş ve geçmişe işle. */
    @PostMapping("/packages/{id}/use")
    public SessionPackageDetailResponse useSession(@AuthenticationPrincipal CustomUserDetails user,
                                                   @PathVariable Long id,
                                                   @Valid @RequestBody(required = false) UseSessionRequest request) {
        return sessionPackageService.useSession(user, id, request);
    }

    /** Yanlışlıkla düşülen bir seansı geri al. */
    @DeleteMapping("/packages/{id}/usages/{usageId}")
    public SessionPackageDetailResponse undoSessionUsage(@AuthenticationPrincipal CustomUserDetails user,
                                                         @PathVariable Long id,
                                                         @PathVariable Long usageId) {
        return sessionPackageService.undoUsage(user, id, usageId);
    }

    /** Seans paketini sil (yalnız sahip). */
    @DeleteMapping("/packages/{id}")
    public ResponseEntity<Void> deleteSessionPackage(@AuthenticationPrincipal CustomUserDetails user,
                                                     @PathVariable Long id) {
        sessionPackageService.delete(user, id);
        return ResponseEntity.noContent().build();
    }

    // ---------- Saat kapatma ----------

    @GetMapping("/blocks")
    public List<TimeBlockResponse> blocks(@AuthenticationPrincipal CustomUserDetails user,
                                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                          @RequestParam(required = false) Long staffId) {
        return timeBlockService.list(user, staffId, from, to);
    }

    @PostMapping("/blocks")
    @ResponseStatus(HttpStatus.CREATED)
    public TimeBlockResponse createBlock(@AuthenticationPrincipal CustomUserDetails user,
                                         @Valid @RequestBody TimeBlockRequest request) {
        return timeBlockService.create(user, request);
    }

    /** Kapatılmış saati güncelle (ör. molayı uzat). Boş alanlar değişmez. */
    @PatchMapping("/blocks/{id}")
    public TimeBlockResponse updateBlock(@AuthenticationPrincipal CustomUserDetails user, @PathVariable Long id,
                                         @Valid @RequestBody TimeBlockUpdateRequest request) {
        return timeBlockService.update(user, id, request);
    }

    @DeleteMapping("/blocks/{id}")
    public ResponseEntity<Void> deleteBlock(@AuthenticationPrincipal CustomUserDetails user, @PathVariable Long id) {
        timeBlockService.delete(user, id);
        return ResponseEntity.noContent().build();
    }

    // ---------- Seçim listeleri ----------

    /** İşletmenin aktif hizmetleri (manuel randevu ekranında seçmek için). */
    @GetMapping("/services")
    public List<ServiceResponse> services(@AuthenticationPrincipal CustomUserDetails user) {
        return catalogService.list(user, false);
    }

    /** İşletmedeki aktif berberler (takvimde sekme / filtre için). */
    @GetMapping("/staff")
    public List<StaffPublicResponse> staff(@AuthenticationPrincipal CustomUserDetails user) {
        return staffService.listBrief(user);
    }
}
