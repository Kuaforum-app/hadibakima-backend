package com.bunyaminbanazili.berberrandevusistemi.repository;

import com.bunyaminbanazili.berberrandevusistemi.entity.BusinessPayment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public interface BusinessPaymentRepository extends JpaRepository<BusinessPayment, Long> {

    List<BusinessPayment> findByBusinessIdOrderByPaidOnDescIdDesc(Long businessId);

    List<BusinessPayment> findByPaidOnBetweenOrderByPaidOnDescIdDesc(LocalDate from, LocalDate to);

    @Query("select coalesce(sum(p.amount), 0) from BusinessPayment p where p.paidOn between :from and :to")
    BigDecimal sumBetween(@Param("from") LocalDate from, @Param("to") LocalDate to);

    boolean existsByExternalRef(String externalRef);
}
