package com.bunyaminbanazili.berberrandevusistemi.repository;

import com.bunyaminbanazili.berberrandevusistemi.entity.TimeBlock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface TimeBlockRepository extends JpaRepository<TimeBlock, Long> {

    @Query("""
            select b from TimeBlock b
            where b.staff.id = :staffId and b.startTime < :to and b.endTime > :from
            order by b.startTime asc
            """)
    List<TimeBlock> findOverlapping(@Param("staffId") Long staffId,
                                    @Param("from") LocalDateTime from,
                                    @Param("to") LocalDateTime to);

    /**
     * Birden çok berberin aralıktaki kapatmaları — TAKVİM için tek sorgu.
     * Gün gün + berber berber sorgu atmak (N+1) 3 berberli işletmede tek takvim açılışında
     * ~84 sorgu üretiyordu; bu metot hepsini 1 sorguya indirir.
     */
    @Query("""
            select b from TimeBlock b
            where b.staff.id in :staffIds and b.startTime < :to and b.endTime > :from
            """)
    List<TimeBlock> findOverlappingForStaff(@Param("staffIds") Collection<Long> staffIds,
                                            @Param("from") LocalDateTime from,
                                            @Param("to") LocalDateTime to);

    @Query("""
            select b from TimeBlock b join fetch b.staff s
            where s.business.id = :businessId
              and (:staffId is null or s.id = :staffId)
              and b.startTime < :to and b.endTime > :from
            order by b.startTime asc
            """)
    List<TimeBlock> findForPanel(@Param("businessId") Long businessId,
                                 @Param("staffId") Long staffId,
                                 @Param("from") LocalDateTime from,
                                 @Param("to") LocalDateTime to);
}
