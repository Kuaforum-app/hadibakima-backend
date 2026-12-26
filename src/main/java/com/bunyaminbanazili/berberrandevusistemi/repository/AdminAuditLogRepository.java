package com.bunyaminbanazili.berberrandevusistemi.repository;

import com.bunyaminbanazili.berberrandevusistemi.entity.AdminAuditLog;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AdminAuditLogRepository extends JpaRepository<AdminAuditLog, Long> {

    List<AdminAuditLog> findAllByOrderByCreatedAtDescIdDesc(Pageable pageable);

    List<AdminAuditLog> findByBusinessIdOrderByCreatedAtDescIdDesc(Long businessId, Pageable pageable);

    List<AdminAuditLog> findByActionAndResolvedAtIsNullOrderByCreatedAtAscIdAsc(String action);
}
