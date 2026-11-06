package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.entity.TimeBlock;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus;
import com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException;
import com.bunyaminbanazili.berberrandevusistemi.exception.ResourceNotFoundException;
import com.bunyaminbanazili.berberrandevusistemi.mapper.DtoMapper;
import com.bunyaminbanazili.berberrandevusistemi.repository.AppointmentRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.TimeBlockRepository;
import com.bunyaminbanazili.berberrandevusistemi.request.TimeBlockRequest;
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
    private final PanelAccess access;
    private final DtoMapper mapper;
    private final Clock clock;

    public TimeBlockService(TimeBlockRepository repository, AppointmentRepository appointments,
                            PanelAccess access, DtoMapper mapper, Clock clock) {
        this.repository = repository;
        this.appointments = appointments;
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
        if (!req.endTime().isAfter(req.startTime())) {
            throw new BadRequestException("Bitiş saati başlangıçtan sonra olmalı");
        }
        if (Duration.between(req.startTime(), req.endTime()).toDays() > 60) {
            throw new BadRequestException("Tek seferde en fazla 60 günlük aralık kapatılabilir");
        }
        Staff staff = access.targetStaff(user, req.staffId());
        LocalDateTime start = req.startTime().truncatedTo(ChronoUnit.MINUTES);
        LocalDateTime end = req.endTime().truncatedTo(ChronoUnit.MINUTES);

        // Kesişen, saati gerçekten kullanan randevular (BLOCKING: onaylı/tamamlandı/gelmedi)
        List<Appointment> clashing = appointments
                .findOverlapping(staff.getId(), start, end, AppointmentStatus.BLOCKING)
                .stream()
                .filter(a -> a.getStartTime().isBefore(end) && a.getEndTime().isAfter(start))
                .toList();

        if (!clashing.isEmpty() && !req.forceOrFalse()) {
            Appointment first = clashing.get(0);
            throw new BadRequestException(
                    "Bu aralıkta " + clashing.size() + " randevu var (ilk: " + first.getCustomerName() + " "
                            + first.getStartTime().format(HHMM) + "). Önce onları taşıyın ya da iptal edin; "
                            + "yine de kapatmak için \"yine de kapat\" seçeneğini kullanın.");
        }

        TimeBlock b = new TimeBlock();
        b.setStaff(staff);
        b.setStartTime(start);
        b.setEndTime(end);
        b.setReason(req.reason() == null || req.reason().isBlank() ? null : req.reason().trim());
        TimeBlock saved = repository.save(b);
        return mapper.toTimeBlock(saved, clashing.size());
    }

    @Transactional
    public void delete(CustomUserDetails user, Long id) {
        TimeBlock b = repository.findById(id)
                .filter(x -> x.getStaff().getBusiness().getId().equals(user.getBusinessId()))
                .filter(x -> user.isOwner() || x.getStaff().getId().equals(user.getStaffId()))
                .orElseThrow(() -> new ResourceNotFoundException("Kapalı saat bulunamadı"));
        repository.delete(b);
    }
}
