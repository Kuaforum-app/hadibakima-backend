package com.bunyaminbanazili.berberrandevusistemi.repository;

import com.bunyaminbanazili.berberrandevusistemi.entity.NotificationLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface NotificationLogRepository extends JpaRepository<NotificationLog, Long> {

    /** İşletmenin [from, to) aralığındaki bildirimleri; staffId verilirse yalnız o personelinkiler. En yenisi önce. */
    @Query("""
            select n from NotificationLog n
            where n.businessId = :businessId
              and n.createdAt >= :from and n.createdAt < :to
              and (:staffId is null or n.staffId = :staffId)
            order by n.createdAt desc, n.id desc
            """)
    List<NotificationLog> findForDay(@Param("businessId") Long businessId, @Param("staffId") Long staffId,
                                     @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    @Modifying
    @Query("delete from NotificationLog n where n.createdAt < :before")
    int deleteOlderThan(@Param("before") LocalDateTime before);
}
