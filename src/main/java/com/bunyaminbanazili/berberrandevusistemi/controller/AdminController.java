package com.bunyaminbanazili.berberrandevusistemi.controller;

import com.bunyaminbanazili.berberrandevusistemi.request.AddNoteRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.AddPaymentRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.CreateBusinessRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.DeleteBusinessRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.ResolveAuditRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.UpdateBusinessRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.UpdateSubscriptionRequest;
import com.bunyaminbanazili.berberrandevusistemi.response.AdminBusinessResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.AdminOverviewResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.AuditLogResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.BusinessResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.InvoiceProfileResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.NoteResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.PaymentResponse;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import com.bunyaminbanazili.berberrandevusistemi.service.AdminAuditService;
import com.bunyaminbanazili.berberrandevusistemi.service.AdminLedgerService;
import com.bunyaminbanazili.berberrandevusistemi.service.AdminService;
import com.bunyaminbanazili.berberrandevusistemi.service.BusinessService;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.util.List;

/** Platform yöneticisi: abonelik satılan işletmeleri açar, yeniler, durdurur. */
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final AdminService adminService;
    private final AdminLedgerService ledgerService;
    private final AdminAuditService auditService;
    private final BusinessService businessService;

    public AdminController(AdminService adminService, AdminLedgerService ledgerService, AdminAuditService auditService,
                           BusinessService businessService) {
        this.adminService = adminService;
        this.ledgerService = ledgerService;
        this.auditService = auditService;
        this.businessService = businessService;
    }

    @GetMapping("/businesses")
    public List<AdminBusinessResponse> businesses() {
        return adminService.list();
    }

    @PostMapping("/businesses")
    @ResponseStatus(HttpStatus.CREATED)
    public AdminBusinessResponse create(@AuthenticationPrincipal CustomUserDetails user,
                                        @Valid @RequestBody CreateBusinessRequest request) {
        return adminService.create(user.getUsername(), request);
    }

    @PatchMapping("/businesses/{id}")
    public AdminBusinessResponse update(@AuthenticationPrincipal CustomUserDetails user,
                                        @PathVariable Long id,
                                        @Valid @RequestBody UpdateSubscriptionRequest request) {
        return adminService.update(user.getUsername(), id, request);
    }

    @DeleteMapping("/businesses/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal CustomUserDetails user,
                       @PathVariable Long id,
                       @Valid @RequestBody DeleteBusinessRequest request) {
        adminService.delete(user.getUsername(), id, request);
    }

    @GetMapping("/overview")
    public AdminOverviewResponse overview() {
        return adminService.overview();
    }

    @GetMapping("/businesses/{id}/payments")
    public List<PaymentResponse> payments(@PathVariable Long id) {
        return ledgerService.payments(id);
    }

    @PostMapping("/businesses/{id}/payments")
    @ResponseStatus(HttpStatus.CREATED)
    public PaymentResponse addPayment(@AuthenticationPrincipal CustomUserDetails user,
                                      @PathVariable Long id,
                                      @Valid @RequestBody AddPaymentRequest request) {
        return ledgerService.addPayment(user.getUsername(), id, request);
    }

    @GetMapping("/payments")
    public List<PaymentResponse> ledger(@RequestParam(required = false)
                                        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                        @RequestParam(required = false)
                                        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ledgerService.ledger(from, to);
    }

    @DeleteMapping("/payments/{paymentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deletePayment(@AuthenticationPrincipal CustomUserDetails user,
                              @PathVariable Long paymentId) {
        ledgerService.deletePayment(user.getUsername(), paymentId);
    }

    @GetMapping("/businesses/{id}/notes")
    public List<NoteResponse> notes(@PathVariable Long id) {
        return ledgerService.notes(id);
    }

    @PostMapping("/businesses/{id}/notes")
    @ResponseStatus(HttpStatus.CREATED)
    public NoteResponse addNote(@AuthenticationPrincipal CustomUserDetails user,
                                @PathVariable Long id,
                                @Valid @RequestBody AddNoteRequest request) {
        return ledgerService.addNote(user.getUsername(), id, request);
    }

    @DeleteMapping("/notes/{noteId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteNote(@AuthenticationPrincipal CustomUserDetails user,
                           @PathVariable Long noteId) {
        ledgerService.deleteNote(user.getUsername(), noteId);
    }

    @GetMapping("/audit")
    public List<AuditLogResponse> audit(@RequestParam(defaultValue = "100") int limit,
                                        @RequestParam(required = false) Long businessId) {
        return auditService.recent(limit, businessId);
    }

    @PatchMapping("/audit/{id}")
    public AuditLogResponse resolveAudit(@AuthenticationPrincipal CustomUserDetails user,
                                         @PathVariable Long id,
                                         @Valid @RequestBody ResolveAuditRequest request) {
        return auditService.resolve(user.getUsername(), id, request.resolved());
    }

    @GetMapping("/businesses/{id}/invoice-profile")
    public ResponseEntity<InvoiceProfileResponse> invoiceProfile(@PathVariable Long id) {
        InvoiceProfileResponse response = ledgerService.invoiceProfile(id);
        return response == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(response);
    }

    // ---------- Yeni admin profil uçları ----------

    @GetMapping("/businesses/{id}/profile")
    public BusinessResponse profile(@PathVariable Long id) {
        return businessService.adminGet(id);
    }

    @PutMapping("/businesses/{id}/profile")
    public BusinessResponse updateProfile(@AuthenticationPrincipal CustomUserDetails user,
                                          @PathVariable Long id,
                                          @Valid @RequestBody UpdateBusinessRequest request) {
        return businessService.adminUpdate(user.getUsername(), id, request);
    }

    @PostMapping("/businesses/{id}/media")
    public BusinessResponse addMedia(@AuthenticationPrincipal CustomUserDetails user,
                                     @PathVariable Long id,
                                     @RequestParam("files") List<MultipartFile> files) {
        return businessService.adminAddMedia(user.getUsername(), id, files);
    }

    @DeleteMapping("/businesses/{id}/media")
    public BusinessResponse removeMedia(@AuthenticationPrincipal CustomUserDetails user,
                                        @PathVariable Long id,
                                        @RequestParam String url) {
        return businessService.adminRemoveMedia(user.getUsername(), id, url);
    }
}
