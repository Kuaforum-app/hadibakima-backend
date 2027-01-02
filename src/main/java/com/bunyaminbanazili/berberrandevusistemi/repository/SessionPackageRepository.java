package com.bunyaminbanazili.berberrandevusistemi.repository;

import com.bunyaminbanazili.berberrandevusistemi.entity.SessionPackage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface SessionPackageRepository extends JpaRepository<SessionPackage, Long> {

    @Query("""
            SELECT p FROM SessionPackage p
            LEFT JOIN FETCH p.service
            WHERE p.business.id = :businessId
            ORDER BY CASE WHEN p.status = com.bunyaminbanazili.berberrandevusistemi.enums.SessionPackageStatus.ACTIVE THEN 0
                          WHEN p.status = com.bunyaminbanazili.berberrandevusistemi.enums.SessionPackageStatus.COMPLETED THEN 1
                          ELSE 2 END,
                     p.updatedAt DESC, p.id DESC
            """)
    List<SessionPackage> findByBusinessIdOrdered(@Param("businessId") Long businessId);

    @Query("""
            SELECT p FROM SessionPackage p
            LEFT JOIN FETCH p.service
            WHERE p.id = :id AND p.business.id = :businessId
            """)
    Optional<SessionPackage> findByIdAndBusinessId(@Param("id") Long id, @Param("businessId") Long businessId);

    @Modifying
    @Query("""
            UPDATE SessionPackage p
            SET p.customerName = :anon, p.customerPhone = '', p.note = null
            WHERE p.status <> com.bunyaminbanazili.berberrandevusistemi.enums.SessionPackageStatus.ACTIVE
              AND p.updatedAt < :cutoff
              AND (p.customerName <> :anon OR p.customerPhone <> '' OR p.note IS NOT NULL)
            """)
    int anonymizeClosedBefore(@Param("cutoff") LocalDateTime cutoff, @Param("anon") String anon);
}
