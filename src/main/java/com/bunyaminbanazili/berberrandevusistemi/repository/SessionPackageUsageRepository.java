package com.bunyaminbanazili.berberrandevusistemi.repository;

import com.bunyaminbanazili.berberrandevusistemi.entity.SessionPackageUsage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SessionPackageUsageRepository extends JpaRepository<SessionPackageUsage, Long> {

    List<SessionPackageUsage> findBySessionPackageIdAndBusinessIdOrderBySessionNumberDescUsedAtDesc(Long packageId, Long businessId);

    Optional<SessionPackageUsage> findByIdAndSessionPackageIdAndBusinessId(Long id, Long packageId, Long businessId);
}
