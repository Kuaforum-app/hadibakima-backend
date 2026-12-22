package com.bunyaminbanazili.berberrandevusistemi.repository;

import com.bunyaminbanazili.berberrandevusistemi.entity.AccountCode;
import com.bunyaminbanazili.berberrandevusistemi.enums.CodePurpose;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;

public interface AccountCodeRepository extends JpaRepository<AccountCode, Long> {

    /**
     * Kilitli okuma: eşzamanlı doğrulama istekleri aynı kod satırında sıraya girer,
     * böylece deneme sayacı (attempts) kaybolmaz ve 5 deneme sınırı aşılmaz.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<AccountCode> findFirstByStaffIdAndPurposeAndUsedAtIsNullOrderByCreatedAtDesc(Long staffId, CodePurpose purpose);

    Optional<AccountCode> findFirstByStaffIdAndPurposeOrderByCreatedAtDesc(Long staffId, CodePurpose purpose);

    /** Yeni kod istenince eskiler geçersiz olur. */
    @Modifying
    @Query("update AccountCode c set c.usedAt = :now where c.staff.id = :staffId and c.purpose = :purpose and c.usedAt is null")
    int invalidateAll(@Param("staffId") Long staffId, @Param("purpose") CodePurpose purpose, @Param("now") LocalDateTime now);

    long countByStaffIdAndPurposeAndCreatedAtAfter(Long staffId, CodePurpose purpose, LocalDateTime after);

    @Query("select coalesce(sum(c.attempts), 0) from AccountCode c where c.staff.id = :staffId and c.purpose = :purpose and c.createdAt > :after")
    long sumAttemptsSince(@Param("staffId") Long staffId, @Param("purpose") CodePurpose purpose, @Param("after") LocalDateTime after);
}
