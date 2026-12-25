package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.entity.AdminAuditLog;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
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
}
