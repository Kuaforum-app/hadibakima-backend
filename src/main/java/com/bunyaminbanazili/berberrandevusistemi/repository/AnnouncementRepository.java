package com.bunyaminbanazili.berberrandevusistemi.repository;

import com.bunyaminbanazili.berberrandevusistemi.entity.Announcement;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface AnnouncementRepository extends JpaRepository<Announcement, Long> {

    List<Announcement> findByBusinessIdOrderByCreatedAtDescIdDesc(Long businessId);

    Optional<Announcement> findByIdAndBusinessId(Long id, Long businessId);

    @Query("""
            SELECT a FROM Announcement a
            WHERE a.business.id = :businessId
              AND a.active = true
              AND a.showOnShowcase = true
              AND (a.expiresAt IS NULL OR a.expiresAt > :now)
            ORDER BY a.createdAt DESC, a.id DESC
            """)
    List<Announcement> findActiveForShowcase(@Param("businessId") Long businessId,
                                             @Param("now") LocalDateTime now);
}
