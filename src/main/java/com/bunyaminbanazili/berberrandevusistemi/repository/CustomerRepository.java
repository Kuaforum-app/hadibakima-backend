package com.bunyaminbanazili.berberrandevusistemi.repository;

import com.bunyaminbanazili.berberrandevusistemi.entity.Customer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface CustomerRepository extends JpaRepository<Customer, Long> {

    List<Customer> findByBusinessId(Long businessId);

    Optional<Customer> findByBusinessIdAndPhone(Long businessId, String phone);

    long deleteByBusinessIdAndPhone(Long businessId, String phone);

    @Modifying
    @Query("delete from Customer c where c.updatedAt < :before and not exists (select 1 from Appointment a where a.business.id = c.business.id and a.customerPhone = c.phone and a.startTime >= :before)")
    int deleteStaleWithoutRecentAppointments(@Param("before") LocalDateTime before);
}
