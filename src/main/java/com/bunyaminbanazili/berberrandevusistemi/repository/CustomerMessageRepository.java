package com.bunyaminbanazili.berberrandevusistemi.repository;

import com.bunyaminbanazili.berberrandevusistemi.entity.CustomerMessage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

public interface CustomerMessageRepository extends JpaRepository<CustomerMessage, Long> {

    boolean existsByAppointmentIdAndType(Long appointmentId, String type);

    Optional<CustomerMessage> findByWaMessageId(String waMessageId);

    @Modifying
    @Transactional
    @Query("delete from CustomerMessage m where m.createdAt < :before")
    int deleteOlderThan(@Param("before") LocalDateTime before);
}
