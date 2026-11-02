package com.bunyaminbanazili.berberrandevusistemi.repository;

import com.bunyaminbanazili.berberrandevusistemi.entity.AccountCode;
import com.bunyaminbanazili.berberrandevusistemi.enums.CodePurpose;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;

public interface AccountCodeRepository extends JpaRepository<AccountCode, Long> {

    Optional<AccountCode> findFirstByStaffIdAndPurposeAndUsedAtIsNullOrderByCreatedAtDesc(Long staffId, CodePurpose purpose);

    Optional<AccountCode> findFirstByStaffIdAndPurposeOrderByCreatedAtDesc(Long staffId, CodePurpose purpose);

    /** Yeni kod istenince eskiler geçersiz olur. */
    @Modifying
    @Query("update AccountCode c set c.usedAt = :now where c.staff.id = :staffId and c.purpose = :purpose and c.usedAt is null")
    int invalidateAll(@Param("staffId") Long staffId, @Param("purpose") CodePurpose purpose, @Param("now") LocalDateTime now);
}
