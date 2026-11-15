package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.entity.TimeBlock;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus;
import com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException;
import com.bunyaminbanazili.berberrandevusistemi.exception.ResourceNotFoundException;
import com.bunyaminbanazili.berberrandevusistemi.mapper.DtoMapper;
import com.bunyaminbanazili.berberrandevusistemi.repository.AppointmentRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.StaffRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.TimeBlockRepository;
import com.bunyaminbanazili.berberrandevusistemi.request.TimeBlockRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.TimeBlockUpdateRequest;
import com.bunyaminbanazili.berberrandevusistemi.response.TimeBlockResponse;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;

/** Saat kapatma: mola, izin, tatil... */
@Service
public class TimeBlockService {

    private static final DateTimeFormatter HHMM = DateTimeFormatter.ofPattern("HH:mm");

    private final TimeBlockRepository repository;
    private final AppointmentRepository appointments;
    private final StaffRepository staffRepository;
    private final PanelAccess access;
    private final DtoMapper mapper;
    private final Clock clock;

    public TimeBlockService(TimeBlockRepository repository, AppointmentRepository appointments,
                            StaffRepository staffRepository, PanelAccess access, DtoMapper mapper, Clock clock) {
        this.repository = repository;
        this.appointments = appointments;
        this.staffRepository = staffRepository;
        this.access = access;
        this.mapper = mapper;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<TimeBlockResponse> list(CustomUserDetails user, Long staffId, LocalDate from, LocalDate to) {
        LocalDate f = from != null ? from : LocalDate.now(clock);
        LocalDate t = to != null ? to : f.plusDays(30);
        Long filter = access.listFilterStaffId(user, staffId);
        return repository.findForPanel(user.getBusinessId(), filter, f.atStartOfDay(), t.plusDays(1).atStartOfDay())
                .stream().map(mapper::toTimeBlock).toList();
    }

    /**
     * Saat kapatma.
     *
     * <p><b>Neden randevu kontrolü:</b> dolu bir güne "tatil" bloğu açıldığında o günün randevuları
     * sessizce müsaitlik dışında kalıyordu — berber panelde randevuları görüyor, müşteri de
     * "onaylandı" sanıyor, ama saat kapanmış oluyor. Kesişen randevu varsa blok açılmaz; sahip
     * önce randevuları taşımalı ya da iptal etmeli.
     *
     * <p>{@code force=true} bilinçli istisna (ör. dükkânı kapatma): yine de kaç randevunun
     * etkilendiğini yanıtın {@code affectedAppointments} alanında görür.
     */
    @Transactional
    public TimeBlockResponse create(CustomUserDetails user, TimeBlockRequest req) {
        LocalDateTime start = req.startTime().truncatedTo(ChronoUnit.MINUTES);
        LocalDateTime end = req.endTime().truncatedTo(ChronoUnit.MINUTES);
        checkRange(start, end);
        Staff target = access.targetStaff(user, req.staffId());
        // M10: onay/taşıma yollarıyla aynı sıra: önce çalışan satır kilidi, sonra çakışma kontrolü.
        // Kilitsiz okumada aynı anda gelen onay, kontrolden sonra bu aralığa randevu koyabiliyordu.
        Staff staff = staffRepository.findByIdForUpdate(target.getId()).orElseThrow();
        int clashes = checkClashes(staff, start, end, req.forceOrFalse());

        TimeBlock b = new TimeBlock();
        b.setStaff(staff);
        b.setStartTime(start);
        b.setEndTime(end);
        b.setReason(req.reason() == null || req.reason().isBlank() ? null : req.reason().trim());
        TimeBlock saved = repository.save(b);
        return mapper.toTimeBlock(saved, clashes);
    }

    /**
     * Kapatılmış saati tek adımda günceller (mobil "uzat": eskiden yeni blok açıp eskisini siliyordu,
     * ikinci adım patlarsa fazladan blok kalıyordu). Kurallar POST ile aynı; bloklar arası çakışmaya
     * POST'ta da bakılmıyor, burada da bakılmaz (bilinçli: üst üste mola zararsız).
     */
    @Transactional
    public TimeBlockResponse update(CustomUserDetails user, Long id, TimeBlockUpdateRequest req) {
        TimeBlock b = findOwned(user, id);
        LocalDateTime start = (req.startTime() != null ? req.startTime() : b.getStartTime()).truncatedTo(ChronoUnit.MINUTES);
        LocalDateTime end = (req.endTime() != null ? req.endTime() : b.getEndTime()).truncatedTo(ChronoUnit.MINUTES);
        checkRange(start, end);
        Staff staff = staffRepository.findByIdForUpdate(b.getStaff().getId()).orElseThrow();
        int clashes = checkClashes(staff, start, end, req.forceOrFalse());

        b.setStartTime(start);
        b.setEndTime(end);
        if (req.reason() != null) {
            b.setReason(req.reason().isBlank() ? null : req.reason().trim());
        }
        return mapper.toTimeBlock(b, clashes);
    }

    private void checkRange(LocalDateTime start, LocalDateTime end) {
        if (!end.isAfter(start)) {
            throw new BadRequestException("Bitiş saati başlangıçtan sonra olmalı");
        }
        if (Duration.between(start, end).toDays() > 60) {
            throw new BadRequestException("Tek seferde en fazla 60 günlük aralık kapatılabilir");
        }
        // M10: tamamen geçmişte kalan aralık kapatılamaz (şu an süren mola kapatılabilir)
        if (!end.isAfter(LocalDateTime.now(clock))) {
            throw new BadRequestException("Geçmiş bir saat aralığı kapatılamaz");
        }
    }

    /** Aralıktaki, saati gerçekten kullanan randevuları sayar (BLOCKING); force yoksa varsa 400. */
    private int checkClashes(Staff staff, LocalDateTime start, LocalDateTime end, boolean force) {
        List<Appointment> clashing = appointments
                .findOverlapping(staff.getId(), start, end, AppointmentStatus.BLOCKING)
                .stream()
                .filter(a -> a.getStartTime().isBefore(end) && a.getEndTime().isAfter(start))
                .toList();
        if (!clashing.isEmpty() && !force) {
            Appointment first = clashing.get(0);
            throw new BadRequestException(
                    "Bu aralıkta " + clashing.size() + " randevu var (ilk: " + first.getCustomerName() + " "
                            + first.getStartTime().format(HHMM) + "). Önce onları taşıyın ya da iptal edin; "
                            + "yine de kapatmak için \"yine de kapat\" seçeneğini kullanın.");
        }
        return clashing.size();
    }

    private TimeBlock findOwned(CustomUserDetails user, Long id) {
        return repository.findById(id)
                .filter(x -> x.getStaff().getBusiness().getId().equals(user.getBusinessId()))
                .filter(x -> user.isOwner() || x.getStaff().getId().equals(user.getStaffId()))
                .orElseThrow(() -> new ResourceNotFoundException("Kapalı saat bulunamadı"));
    }

    @Transactional
    public void delete(CustomUserDetails user, Long id) {
        repository.delete(findOwned(user, id));
    }
}
