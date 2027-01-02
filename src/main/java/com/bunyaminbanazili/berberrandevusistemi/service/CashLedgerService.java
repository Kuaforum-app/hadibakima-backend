package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.CashEntry;
import com.bunyaminbanazili.berberrandevusistemi.entity.SessionPackage;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus;
import com.bunyaminbanazili.berberrandevusistemi.enums.CashCategory;
import com.bunyaminbanazili.berberrandevusistemi.enums.CashEntryType;
import com.bunyaminbanazili.berberrandevusistemi.enums.CashPaymentMethod;
import com.bunyaminbanazili.berberrandevusistemi.enums.SessionPackageStatus;
import com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException;
import com.bunyaminbanazili.berberrandevusistemi.exception.ResourceNotFoundException;
import com.bunyaminbanazili.berberrandevusistemi.repository.AppointmentRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.CashEntryRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.SessionPackageRepository;
import com.bunyaminbanazili.berberrandevusistemi.request.CreateCashEntryRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.UpdateCashEntryRequest;
import com.bunyaminbanazili.berberrandevusistemi.response.CashEntryResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.CashSummaryResponse;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** İşletme sahibine özel kasa / gelir-gider takibi (tamamlanan randevular + paket alacağı + manuel hareketler). */
@Service
public class CashLedgerService {

    private final CashEntryRepository cashEntries;
    private final AppointmentRepository appointments;
    private final SessionPackageRepository packages;
    private final BusinessRepository businesses;
    private final PanelAccess access;
    private final Clock clock;

    public CashLedgerService(CashEntryRepository cashEntries, AppointmentRepository appointments,
                             SessionPackageRepository packages, BusinessRepository businesses,
                             PanelAccess access, Clock clock) {
        this.cashEntries = cashEntries;
        this.appointments = appointments;
        this.packages = packages;
        this.businesses = businesses;
        this.access = access;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public CashSummaryResponse summary(CustomUserDetails user, LocalDate from, LocalDate to) {
        Long businessId = user.getBusinessId();
        LocalDate today = LocalDate.now(clock);
        LocalDateTime now = LocalDateTime.now(clock);

        LocalDate end = to != null ? to : today;
        LocalDate start = from != null ? from : end.withDayOfMonth(1);
        if (start.isAfter(end)) {
            throw new BadRequestException("Başlangıç tarihi bitiş tarihinden sonra olamaz");
        }
        if (ChronoUnit.DAYS.between(start, end) > 366) {
            throw new BadRequestException("Tarih aralığı 366 günden uzun olamaz");
        }

        // 1. Tamamlanan randevulardan gelen gelir (mevcut randevularla çift kayıt açmadan)
        List<Appointment> appts = appointments.findForPanel(
                businessId, null, start.atStartOfDay(), end.plusDays(1).atStartOfDay()
        );
        BigDecimal appointmentIncome = BigDecimal.ZERO;
        long completedCount = 0;
        for (Appointment a : appts) {
            if (a.getStatus() == AppointmentStatus.COMPLETED && !a.getStartTime().isAfter(now)) {
                completedCount++;
                if (a.getTotalPrice() != null) {
                    appointmentIncome = appointmentIncome.add(a.getTotalPrice());
                }
            }
        }

        // 2. Manuel kasa hareketleri
        List<CashEntry> list = cashEntries.findByBusinessIdAndDateRange(businessId, start, end);
        BigDecimal manualIncome = BigDecimal.ZERO;
        BigDecimal totalExpense = BigDecimal.ZERO;

        Map<CashPaymentMethod, BigDecimal[]> byMethod = new EnumMap<>(CashPaymentMethod.class);
        for (CashPaymentMethod pm : CashPaymentMethod.values()) {
            byMethod.put(pm, new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
        }
        Map<CashCategory, BigDecimal> expenseCatTotals = new EnumMap<>(CashCategory.class);
        Map<CashCategory, Long> expenseCatCounts = new EnumMap<>(CashCategory.class);

        List<CashEntryResponse> entryResponses = new ArrayList<>(list.size());
        for (CashEntry e : list) {
            entryResponses.add(toResponse(e));
            BigDecimal[] pair = byMethod.get(e.getPaymentMethod());
            if (e.getEntryType() == CashEntryType.INCOME) {
                manualIncome = manualIncome.add(e.getAmount());
                pair[0] = pair[0].add(e.getAmount());
            } else {
                totalExpense = totalExpense.add(e.getAmount());
                pair[1] = pair[1].add(e.getAmount());
                expenseCatTotals.merge(e.getCategory(), e.getAmount(), BigDecimal::add);
                expenseCatCounts.merge(e.getCategory(), 1L, Long::sum);
            }
        }

        // 3. Aktif seans paketlerinden bekleyen alacak
        BigDecimal pendingReceivable = BigDecimal.ZERO;
        long pendingPkgCount = 0;
        for (SessionPackage p : packages.findByBusinessIdOrdered(businessId)) {
            if (p.getStatus() != SessionPackageStatus.ACTIVE) continue;
            BigDecimal total = p.getTotalPrice() != null ? p.getTotalPrice() : BigDecimal.ZERO;
            BigDecimal paid = p.getPaidAmount() != null ? p.getPaidAmount() : BigDecimal.ZERO;
            BigDecimal rem = total.subtract(paid);
            if (rem.compareTo(BigDecimal.ZERO) > 0) {
                pendingReceivable = pendingReceivable.add(rem);
                pendingPkgCount++;
            }
        }

        List<CashSummaryResponse.MethodSummary> methodSummaries = new ArrayList<>();
        for (CashPaymentMethod pm : CashPaymentMethod.values()) {
            BigDecimal[] pair = byMethod.get(pm);
            methodSummaries.add(new CashSummaryResponse.MethodSummary(pm, pair[0], pair[1], pair[0].subtract(pair[1])));
        }

        List<CashSummaryResponse.CategorySummary> categorySummaries = expenseCatTotals.entrySet().stream()
                .map(en -> new CashSummaryResponse.CategorySummary(
                        en.getKey(), en.getValue(), expenseCatCounts.getOrDefault(en.getKey(), 0L)))
                .sorted(Comparator.comparing(CashSummaryResponse.CategorySummary::total).reversed())
                .toList();

        BigDecimal totalIncome = appointmentIncome.add(manualIncome);
        BigDecimal netCash = totalIncome.subtract(totalExpense);

        return new CashSummaryResponse(
                start,
                end,
                appointmentIncome,
                completedCount,
                manualIncome,
                totalIncome,
                totalExpense,
                netCash,
                pendingReceivable,
                pendingPkgCount,
                methodSummaries,
                categorySummaries,
                entryResponses
        );
    }

    @Transactional
    public CashEntryResponse create(CustomUserDetails user, CreateCashEntryRequest req) {
        validateTypeAndCategory(req.entryType(), req.category());
        LocalDate today = LocalDate.now(clock);
        LocalDate date = req.entryDate() != null ? req.entryDate() : today;
        validateDate(date, today);

        Business business = businesses.findById(user.getBusinessId())
                .orElseThrow(() -> new ResourceNotFoundException("İşletme bulunamadı"));
        Staff staff = access.currentStaff(user);
        LocalDateTime now = LocalDateTime.now(clock);

        CashEntry entry = new CashEntry();
        entry.setBusiness(business);
        entry.setStaffId(staff.getId());
        entry.setStaffName(staff.getFullName());
        entry.setEntryType(req.entryType());
        entry.setCategory(req.category());
        entry.setPaymentMethod(req.paymentMethod());
        entry.setAmount(req.amount());
        entry.setEntryDate(date);
        entry.setDescription(trimOrNull(req.description()));
        entry.setCreatedAt(now);
        entry.setUpdatedAt(now);

        return toResponse(cashEntries.save(entry));
    }

    @Transactional
    public CashEntryResponse update(CustomUserDetails user, Long id, UpdateCashEntryRequest req) {
        CashEntry entry = cashEntries.findByIdAndBusinessId(id, user.getBusinessId())
                .orElseThrow(() -> new ResourceNotFoundException("Kasa hareketi bulunamadı"));

        CashEntryType nextType = req.entryType() != null ? req.entryType() : entry.getEntryType();
        CashCategory nextCategory = req.category() != null ? req.category() : entry.getCategory();
        validateTypeAndCategory(nextType, nextCategory);

        if (req.entryDate() != null) {
            validateDate(req.entryDate(), LocalDate.now(clock));
            entry.setEntryDate(req.entryDate());
        }
        entry.setEntryType(nextType);
        entry.setCategory(nextCategory);
        if (req.paymentMethod() != null) entry.setPaymentMethod(req.paymentMethod());
        if (req.amount() != null) entry.setAmount(req.amount());
        if (req.description() != null) entry.setDescription(trimOrNull(req.description()));
        entry.setUpdatedAt(LocalDateTime.now(clock));

        return toResponse(cashEntries.save(entry));
    }

    @Transactional
    public void delete(CustomUserDetails user, Long id) {
        CashEntry entry = cashEntries.findByIdAndBusinessId(id, user.getBusinessId())
                .orElseThrow(() -> new ResourceNotFoundException("Kasa hareketi bulunamadı"));
        cashEntries.delete(entry);
    }

    private static void validateTypeAndCategory(CashEntryType type, CashCategory category) {
        if (category.entryType() != type) {
            throw new BadRequestException("Seçilen kategori hareket türüyle uyuşmuyor");
        }
    }

    private static void validateDate(LocalDate date, LocalDate today) {
        if (date.isBefore(today.minusYears(5)) || date.isAfter(today.plusYears(1))) {
            throw new BadRequestException("Tarih geçerli aralıkta değil");
        }
    }

    private static String trimOrNull(String s) {
        if (s == null) return null;
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

    private static CashEntryResponse toResponse(CashEntry e) {
        return new CashEntryResponse(
                e.getId(),
                e.getEntryType(),
                e.getCategory(),
                e.getPaymentMethod(),
                e.getAmount(),
                e.getEntryDate(),
                e.getDescription(),
                e.getStaffName(),
                e.getCreatedAt(),
                e.getUpdatedAt()
        );
    }
}
