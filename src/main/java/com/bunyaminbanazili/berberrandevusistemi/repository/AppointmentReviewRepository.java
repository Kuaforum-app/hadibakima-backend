package com.bunyaminbanazili.berberrandevusistemi.repository;

import com.bunyaminbanazili.berberrandevusistemi.entity.AppointmentReview;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface AppointmentReviewRepository extends JpaRepository<AppointmentReview, Long> {

    List<AppointmentReview> findByBusinessIdOrderByCreatedAtDescIdDesc(Long businessId);

    Optional<AppointmentReview> findByAppointmentId(Long appointmentId);

    Optional<AppointmentReview> findByIdAndBusinessId(Long id, Long businessId);

    @Query("SELECT AVG(r.rating), COUNT(r) FROM AppointmentReview r WHERE r.business.id = :businessId")
    List<Object[]> summarizeByBusinessId(@Param("businessId") Long businessId);

    @Modifying
    @Query("""
            UPDATE AppointmentReview r
            SET r.customerDisplayName = :anon
            WHERE r.createdAt < :cutoff AND r.customerDisplayName <> :anon
            """)
    int anonymizeOlderThan(@Param("cutoff") LocalDateTime cutoff, @Param("anon") String anon);
}
