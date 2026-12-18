package com.bunyaminbanazili.berberrandevusistemi.repository;

import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.entity.CustomerMessage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface CustomerMessageRepository extends JpaRepository<CustomerMessage, Long> {

    boolean existsByAppointmentIdAndType(Long appointmentId, String type);

    Optional<CustomerMessage> findByWaMessageId(String waMessageId);

    @Modifying
    @Transactional
    @Query("delete from CustomerMessage m where m.createdAt < :before")
    int deleteOlderThan(@Param("before") LocalDateTime before);

    boolean existsByAppointmentIdAndTypeAndAppointmentStart(Long appointmentId, String type, LocalDateTime appointmentStart);

    /** Bu randevu saati için verilen durumda (ör. FAILED) kayıt var mı. */
    boolean existsByAppointmentIdAndAppointmentStartAndStatus(Long appointmentId, LocalDateTime appointmentStart, String status);

    boolean existsByAppointmentIdAndTypeAndAppointmentStartAndCreatedAtGreaterThanEqual(Long appointmentId, String type, LocalDateTime appointmentStart, LocalDateTime createdAt);

    /** Müşteriye mesaj gidebilecek onaylı randevular: (from, to] arasında başlayan, telefonlu, işletmesi aktif ve bu saat için bu türde kaydı olmayanlar. */
    @Query("""
            select a from Appointment a join fetch a.business b
            where a.status = com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus.CONFIRMED
              and a.customerPhone is not null and a.customerPhone <> ''
              and b.active = true
              and a.startTime > :from and a.startTime <= :to
              and not exists (select 1 from CustomerMessage m
                              where m.appointmentId = a.id and m.type = :type and m.appointmentStart = a.startTime)
            order by a.startTime asc
            """)
    List<Appointment> findMessageCandidates(@Param("type") String type, @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);
}
