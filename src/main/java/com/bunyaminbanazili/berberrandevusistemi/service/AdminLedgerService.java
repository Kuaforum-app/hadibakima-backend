package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.BusinessNote;
import com.bunyaminbanazili.berberrandevusistemi.entity.BusinessPayment;
import com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException;
import com.bunyaminbanazili.berberrandevusistemi.exception.ResourceNotFoundException;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessNoteRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessPaymentRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.InvoiceProfileRepository;
import com.bunyaminbanazili.berberrandevusistemi.request.AddNoteRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.AddPaymentRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.UpdateSubscriptionRequest;
import com.bunyaminbanazili.berberrandevusistemi.response.InvoiceProfileResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.NoteResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.PaymentResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class AdminLedgerService {

    private final BusinessPaymentRepository paymentRepository;
    private final BusinessNoteRepository noteRepository;
    private final InvoiceProfileRepository invoiceProfileRepository;
    private final AdminService adminService;
    private final AdminAuditService audit;
    private final Clock clock;

    public AdminLedgerService(BusinessPaymentRepository paymentRepository,
                              BusinessNoteRepository noteRepository,
                              InvoiceProfileRepository invoiceProfileRepository,
                              AdminService adminService,
                              AdminAuditService audit,
                              Clock clock) {
        this.paymentRepository = paymentRepository;
        this.noteRepository = noteRepository;
        this.invoiceProfileRepository = invoiceProfileRepository;
        this.adminService = adminService;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional
    public PaymentResponse addPayment(String actor, Long businessId, AddPaymentRequest r) {
        Business b = adminService.findBusiness(businessId);
        BusinessPayment p = new BusinessPayment();
        p.setBusinessId(b.getId());
        p.setBusinessName(b.getName());
        p.setAmount(r.amount());
        p.setPaidOn(r.paidOn());
        p.setMethod(r.method());
        p.setNote(r.note() != null ? r.note().trim() : null);
        p.setCreatedBy(actor);
        p.setCreatedAt(LocalDateTime.now(clock));
        paymentRepository.save(p);

        if (r.extendYears() != null || r.extendMonths() != null) {
            adminService.update(actor, businessId,
                    new UpdateSubscriptionRequest(r.extendYears(), null, null, null, null, null, null, null, r.extendMonths()));
        }

        audit.log(actor, b, "ODEME_EKLENDI", r.amount() + " TL " + r.method());
        return PaymentResponse.from(p);
    }

    @Transactional(readOnly = true)
    public List<PaymentResponse> payments(Long businessId) {
        adminService.findBusiness(businessId);
        return paymentRepository.findByBusinessIdOrderByPaidOnDescIdDesc(businessId)
                .stream()
                .map(PaymentResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<PaymentResponse> ledger(LocalDate from, LocalDate to) {
        LocalDate today = LocalDate.now(clock);
        LocalDate toDate = to != null ? to : today;
        LocalDate fromDate = from != null ? from : toDate.minusMonths(12);
        if (fromDate.isAfter(toDate)) {
            throw new BadRequestException("Başlangıç tarihi bitişten sonra olamaz");
        }
        return paymentRepository.findByPaidOnBetweenOrderByPaidOnDescIdDesc(fromDate, toDate)
                .stream()
                .map(PaymentResponse::from)
                .toList();
    }

    @Transactional
    public void deletePayment(String actor, Long paymentId) {
        BusinessPayment p = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Ödeme bulunamadı"));
        if (p.getExternalRef() != null && !p.getExternalRef().isBlank()) {
            throw new BadRequestException("Kart ödemesi silinemez, kayıt iyzico'dan geliyor. İadeyi iyzico panelinden yapın.");
        }
        paymentRepository.delete(p);
        audit.log(actor, null, "ODEME_SILINDI",
                p.getBusinessName() + " " + p.getAmount() + " TL " + p.getPaidOn());
    }

    @Transactional
    public NoteResponse addNote(String actor, Long businessId, AddNoteRequest r) {
        Business b = adminService.findBusiness(businessId);
        BusinessNote n = new BusinessNote();
        n.setBusinessId(b.getId());
        n.setText(r.text().trim());
        n.setCreatedBy(actor);
        n.setCreatedAt(LocalDateTime.now(clock));
        noteRepository.save(n);
        audit.log(actor, b, "NOT_EKLENDI", null);
        return NoteResponse.from(n);
    }

    @Transactional(readOnly = true)
    public List<NoteResponse> notes(Long businessId) {
        adminService.findBusiness(businessId);
        return noteRepository.findByBusinessIdOrderByCreatedAtDescIdDesc(businessId)
                .stream()
                .map(NoteResponse::from)
                .toList();
    }

    @Transactional
    public void deleteNote(String actor, Long noteId) {
        BusinessNote n = noteRepository.findById(noteId)
                .orElseThrow(() -> new ResourceNotFoundException("Not bulunamadı"));
        noteRepository.delete(n);
        audit.log(actor, null, "NOT_SILINDI", null);
    }

    @Transactional(readOnly = true)
    public InvoiceProfileResponse invoiceProfile(Long businessId) {
        adminService.findBusiness(businessId);
        return invoiceProfileRepository.findById(businessId)
                .map(InvoiceProfileResponse::from)
                .orElse(null);
    }
}
