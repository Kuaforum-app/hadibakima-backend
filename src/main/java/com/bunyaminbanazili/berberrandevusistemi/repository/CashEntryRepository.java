package com.bunyaminbanazili.berberrandevusistemi.repository;

import com.bunyaminbanazili.berberrandevusistemi.entity.CashEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface CashEntryRepository extends JpaRepository<CashEntry, Long> {

    @Query("""
            SELECT c FROM CashEntry c
            WHERE c.business.id = :businessId
              AND c.entryDate >= :from AND c.entryDate <= :to
            ORDER BY c.entryDate DESC, c.id DESC
            """)
    List<CashEntry> findByBusinessIdAndDateRange(@Param("businessId") Long businessId,
                                                 @Param("from") LocalDate from,
                                                 @Param("to") LocalDate to);

    Optional<CashEntry> findByIdAndBusinessId(Long id, Long businessId);
}
