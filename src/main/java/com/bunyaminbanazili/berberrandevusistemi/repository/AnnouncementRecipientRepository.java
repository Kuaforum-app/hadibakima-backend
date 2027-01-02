package com.bunyaminbanazili.berberrandevusistemi.repository;

import com.bunyaminbanazili.berberrandevusistemi.entity.AnnouncementRecipient;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface AnnouncementRecipientRepository extends JpaRepository<AnnouncementRecipient, Long> {

    List<AnnouncementRecipient> findByAnnouncementIdOrderByIdAsc(Long announcementId);

    Optional<AnnouncementRecipient> findByIdAndAnnouncementIdAndBusinessId(Long id, Long announcementId, Long businessId);

    @Query("""
            SELECT r.announcement.id, r.status, COUNT(r)
            FROM AnnouncementRecipient r
            WHERE r.business.id = :businessId
            GROUP BY r.announcement.id, r.status
            """)
    List<Object[]> countByAnnouncementAndStatus(@Param("businessId") Long businessId);

    @Modifying
    @Query("""
            UPDATE AnnouncementRecipient r
            SET r.customerName = :anonymous, r.customerPhone = '0000000000'
            WHERE r.announcement.id IN (
                SELECT a.id FROM Announcement a WHERE a.createdAt < :cutoff
            )
              AND r.customerName <> :anonymous
            """)
    int anonymizeOlderThan(@Param("cutoff") LocalDateTime cutoff, @Param("anonymous") String anonymous);
}
