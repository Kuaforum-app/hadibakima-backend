package com.bunyaminbanazili.berberrandevusistemi.repository;

import com.bunyaminbanazili.berberrandevusistemi.entity.StaffInvite;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface StaffInviteRepository extends JpaRepository<StaffInvite, Long> {

    Optional<StaffInvite> findByCodeHash(String codeHash);

    boolean existsByCodeHash(String codeHash);

    Optional<StaffInvite> findByIdAndBusinessId(Long id, Long businessId);

    /** Henüz kullanılmamış, iptal edilmemiş ve süresi dolmamış davetler (yeni önce). */
    @Query("""
            select i from StaffInvite i
            where i.business.id = :businessId and i.usedAt is null and i.canceledAt is null and i.expiresAt > :now
            order by i.createdAt desc
            """)
    List<StaffInvite> findPending(@Param("businessId") Long businessId, @Param("now") LocalDateTime now);
}
