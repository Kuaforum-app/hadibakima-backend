package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.entity.TimeBlock;
import com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException;
import com.bunyaminbanazili.berberrandevusistemi.exception.ResourceNotFoundException;
import com.bunyaminbanazili.berberrandevusistemi.mapper.DtoMapper;
import com.bunyaminbanazili.berberrandevusistemi.repository.TimeBlockRepository;
import com.bunyaminbanazili.berberrandevusistemi.request.TimeBlockRequest;
import com.bunyaminbanazili.berberrandevusistemi.response.TimeBlockResponse;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

/** Saat kapatma: mola, izin, tatil... */
@Service
public class TimeBlockService {

    private final TimeBlockRepository repository;
    private final PanelAccess access;
    private final DtoMapper mapper;
    private final Clock clock;

    public TimeBlockService(TimeBlockRepository repository, PanelAccess access, DtoMapper mapper, Clock clock) {
        this.repository = repository;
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

    @Transactional
    public TimeBlockResponse create(CustomUserDetails user, TimeBlockRequest req) {
        if (!req.endTime().isAfter(req.startTime())) {
            throw new BadRequestException("Bitiş saati başlangıçtan sonra olmalı");
        }
        if (Duration.between(req.startTime(), req.endTime()).toDays() > 60) {
            throw new BadRequestException("Tek seferde en fazla 60 günlük aralık kapatılabilir");
        }
        Staff staff = access.targetStaff(user, req.staffId());
        TimeBlock b = new TimeBlock();
        b.setStaff(staff);
        b.setStartTime(req.startTime().truncatedTo(ChronoUnit.MINUTES));
        b.setEndTime(req.endTime().truncatedTo(ChronoUnit.MINUTES));
        b.setReason(req.reason() == null || req.reason().isBlank() ? null : req.reason().trim());
        return mapper.toTimeBlock(repository.save(b));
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
