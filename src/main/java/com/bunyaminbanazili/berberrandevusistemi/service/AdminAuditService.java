package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.entity.AdminAuditLog;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException;
import com.bunyaminbanazili.berberrandevusistemi.exception.ResourceNotFoundException;
import com.bunyaminbanazili.berberrandevusistemi.repository.AdminAuditLogRepository;
import com.bunyaminbanazili.berberrandevusistemi.response.AuditLogResponse;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class AdminAuditService {

    public static final String CARD_DUPLICATE = "KART_FAZLA";

    private final AdminAuditLogRepository auditRepository;
    private final Clock clock;

    public AdminAuditService(AdminAuditLogRepository auditRepository, Clock clock) {
        this.auditRepository = auditRepository;
        this.clock = clock;
    }

    @Transactional
    public void log(String actor, Business b, String action, String detail) {
        AdminAuditLog log = new AdminAuditLog();
        log.setActor(actor);
        log.setBusinessId(b != null ? b.getId() : null);
        log.setBusinessName(b != null ? b.getName() : null);
        log.setAction(action);
        if (detail != null && detail.length() > 500) {
            log.setDetail(detail.substring(0, 500));
        } else {
            log.setDetail(detail);
        }
        log.setCreatedAt(LocalDateTime.now(clock));
        auditRepository.save(log);
    }

    @Transactional(readOnly = true)
    public List<AuditLogResponse> recent(int limit, Long businessId) {
        int clamped = Math.max(1, Math.min(limit, 500));
        PageRequest pageable = PageRequest.of(0, clamped);
        List<AdminAuditLog> logs = businessId != null
                ? auditRepository.findByBusinessIdOrderByCreatedAtDescIdDesc(businessId, pageable)
                : auditRepository.findAllByOrderByCreatedAtDescIdDesc(pageable);
        return logs.stream()
                .map(AuditLogResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<AuditLogResponse> openCardDuplicates() {
        return auditRepository.findByActionAndResolvedAtIsNullOrderByCreatedAtAscIdAsc(CARD_DUPLICATE).stream()
                .map(AuditLogResponse::from)
                .toList();
    }

    @Transactional
    public AuditLogResponse resolve(String actor, Long id, boolean resolved) {
        AdminAuditLog log = auditRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Kayıt bulunamadı"));
        if (!CARD_DUPLICATE.equals(log.getAction())) {
            throw new BadRequestException("Bu kayıt kapatılamaz");
        }
        if (resolved) {
            if (log.getResolvedAt() == null) {
                log.setResolvedAt(LocalDateTime.now(clock));
                log.setResolvedBy(actor);
            }
        } else {
            log.setResolvedAt(null);
            log.setResolvedBy(null);
        }
        return AuditLogResponse.from(log);
    }
}
