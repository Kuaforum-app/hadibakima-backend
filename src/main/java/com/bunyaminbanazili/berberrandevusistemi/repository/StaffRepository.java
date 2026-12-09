package com.bunyaminbanazili.berberrandevusistemi.repository;

import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface StaffRepository extends JpaRepository<Staff, Long> {

    Optional<Staff> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    Optional<Staff> findByGoogleSubject(String googleSubject);

    Optional<Staff> findByAppleSubject(String appleSubject);

    Optional<Staff> findByIdAndBusinessId(Long id, Long businessId);

    List<Staff> findByBusinessIdOrderBySortOrderAscIdAsc(Long businessId);

    List<Staff> findByBusinessIdAndActiveTrueOrderBySortOrderAscIdAsc(Long businessId);

    long countByBusinessId(Long businessId);

    long countByBusinessIdAndActiveTrue(Long businessId);

    /** Aynı berbere aynı anda iki randevu yazılmasını engellemek için satır kilidi. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Staff s where s.id = :id")
    Optional<Staff> findByIdForUpdate(@Param("id") Long id);
}
