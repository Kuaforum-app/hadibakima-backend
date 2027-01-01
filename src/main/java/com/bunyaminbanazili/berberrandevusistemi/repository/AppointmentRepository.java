package com.bunyaminbanazili.berberrandevusistemi.repository;

import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AppointmentRepository extends JpaRepository<Appointment, Long> {

    /** Berberin [from, to) aralığıyla çakışan randevuları (müsaitlik hesabı için). */
    @Query("""
            select a from Appointment a
            where a.staff.id = :staffId
              and a.status in :statuses
              and a.startTime < :to and a.endTime > :from
            """)
    List<Appointment> findOverlapping(@Param("staffId") Long staffId,
                                      @Param("from") LocalDateTime from,
                                      @Param("to") LocalDateTime to,
                                      @Param("statuses") Collection<AppointmentStatus> statuses);

    /** Çalışan listesi için tek sorguda çakışan randevuları getirir (N+1 önleme). */
    @Query("""
            select a from Appointment a
            where a.staff.id in :staffIds
              and a.status in :statuses
              and a.startTime < :to and a.endTime > :from
            """)
    List<Appointment> findOverlappingForStaff(@Param("staffIds") Collection<Long> staffIds,
                                              @Param("from") LocalDateTime from,
                                              @Param("to") LocalDateTime to,
                                              @Param("statuses") Collection<AppointmentStatus> statuses);

    /** Panel listesi: işletmenin (isteğe bağlı tek berberin) belirli aralıktaki randevuları. */
    @Query("""
            select distinct a from Appointment a
            join fetch a.staff s
            left join fetch a.services
            where a.business.id = :businessId
              and (:staffId is null or s.id = :staffId)
              and a.startTime >= :from and a.startTime < :to
            order by a.startTime asc
            """)
    List<Appointment> findForPanel(@Param("businessId") Long businessId,
                                   @Param("staffId") Long staffId,
                                   @Param("from") LocalDateTime from,
                                   @Param("to") LocalDateTime to);

    @Query("""
            select a from Appointment a
            join fetch a.staff
            join fetch a.business
            left join fetch a.services
            where a.manageToken = :token
            """)
    Optional<Appointment> findByManageToken(@Param("token") String token);

    /**
     * Müşteri iptali için satır kilidi: aynı link aynı anda iki kez tıklanınca iki istek de
     * "aktif" görüp iki kez iptal etmesin (işletmeye çift bildirim gitmesin).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Appointment a where a.manageToken = :token")
    Optional<Appointment> findByManageTokenForUpdate(@Param("token") String token);

    Optional<Appointment> findByIdAndBusinessId(Long id, Long businessId);

    /**
     * Panel yazma yolları için satır kilidi: approve/reject/reschedule/updateStatus
     * bu metotla randevuyu kilitli okur; ikinci istek güncel durumu görür.
     * join fetch KULLANILMAZ: PostgreSQL dış birleştirmede FOR UPDATE'e izin vermez.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Appointment a where a.id = :id and a.business.id = :businessId")
    Optional<Appointment> findByIdAndBusinessIdForUpdate(@Param("id") Long id, @Param("businessId") Long businessId);

    /** Aynı telefonun bu işletmede gelecekteki aktif randevu sayısı (spam koruması). */
    @Query("""
            select count(a) from Appointment a
            where a.business.id = :businessId and a.customerPhone = :phone
              and a.status in :statuses and a.startTime > :now
            """)
    long countActiveByPhone(@Param("businessId") Long businessId,
                            @Param("phone") String phone,
                            @Param("now") LocalDateTime now,
                            @Param("statuses") Collection<AppointmentStatus> statuses);

    /** Manuel randevu eklerken müşteri önerisi: işletmenin daha önce randevu almış müşterileri. */
    @Query("""
            select new com.bunyaminbanazili.berberrandevusistemi.response.CustomerSummaryResponse(
                max(a.customerName), a.customerPhone, count(a), max(a.startTime))
            from Appointment a
            where a.business.id = :businessId
              and (:staffId is null or a.staff.id = :staffId)
              and a.customerPhone is not null
              and (:q is null or lower(a.customerName) like lower(concat('%', :q, '%'))
                   or a.customerPhone like concat('%', :q, '%'))
            group by a.customerPhone
            order by max(a.startTime) desc
            """)
    List<com.bunyaminbanazili.berberrandevusistemi.response.CustomerSummaryResponse> findCustomers(
            @Param("businessId") Long businessId, @Param("staffId") Long staffId, @Param("q") String q,
            org.springframework.data.domain.Pageable pageable);

    /**
     * Saati geçmiş ama hâlâ yanıt bekleyen istekler (otomatik düşürülür).
     * Kilitli: onayla aynı anda gelirse onaylanmış randevu "süresi doldu" diye ezilmesin
     * (PostgreSQL kilit beklendikten sonra satırı yeniden süzer, artık PENDING değilse dönmez).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select a from Appointment a
            where a.status = com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus.PENDING
              and a.proposedStartTime is null
              and a.startTime <= :now
            """)
    List<Appointment> findOverduePending(@Param("now") LocalDateTime now);

    /** Yakında başlayacak, henüz hatırlatma gönderilmemiş bekleyen istekler. */
    @Query("""
            select a from Appointment a
            join fetch a.staff
            join fetch a.business
            where a.status = com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus.PENDING
              and a.proposedStartTime is null
              and a.reminderSentAt is null
              and a.startTime > :now and a.startTime <= :until
            """)
    List<Appointment> findPendingNeedingReminder(@Param("now") LocalDateTime now,
                                                 @Param("until") LocalDateTime until);

    List<Appointment> findByBusinessIdAndIdIn(Long businessId, Collection<Long> ids);

    /** Başlangıcı (from, until] aralığında olan, bu saat için personel hatırlatması gitmemiş onaylı randevular. */
    @Query("""
            select a from Appointment a
            join fetch a.staff
            join fetch a.business
            where a.status = com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus.CONFIRMED
              and a.startTime > :from and a.startTime <= :until
              and (a.staffReminderFor is null or a.staffReminderFor <> a.startTime)
            """)
    List<Appointment> findConfirmedNeedingStaffReminder(@Param("from") LocalDateTime from,
                                                        @Param("until") LocalDateTime until);

    /**
     * KVKK saklama süresi: eski randevulardaki müşteri bilgilerini siler. Ciro ve istatistik için tutar, tarih
     * ve hizmetler kalır; kişiyi tanımlayan ad, telefon ve not kalmaz.
     */
    @org.springframework.data.jpa.repository.Modifying
    @Query("""
            update Appointment a
            set a.customerName = :anonymous, a.customerPhone = null, a.note = null, a.rejectReason = null
            where a.startTime < :before and (a.customerPhone is not null or a.customerName <> :anonymous)
            """)
    int anonymizeBefore(@Param("before") LocalDateTime before, @Param("anonymous") String anonymous);

    /** Yönetici paneli: işletme başına belirli tarihten beri gelen istek/randevu sayısı. */
    @Query("select a.business.id, count(a) from Appointment a where a.createdAt >= :since group by a.business.id")
    List<Object[]> countCreatedSinceByBusiness(@Param("since") LocalDateTime since);

    /** Bekleyen önerileri (proposedStartTime dolu) çakışma kontrolüne dahil etmek için. */
    @Query("""
            select a from Appointment a
            where a.proposedStaff.id = :staffId
              and a.status in :statuses
              and a.proposedStartTime < :to and a.proposedEndTime > :from
            """)
    List<Appointment> findProposalsOverlapping(@Param("staffId") Long staffId,
                                               @Param("from") LocalDateTime from,
                                               @Param("to") LocalDateTime to,
                                               @Param("statuses") Collection<AppointmentStatus> statuses);

    /** Çalışan listesi için tek sorguda çakışan önerileri getirir (N+1 önleme). */
    @Query("""
            select a from Appointment a
            where a.proposedStaff.id in :staffIds
              and a.status in :statuses
              and a.proposedStartTime < :to and a.proposedEndTime > :from
            """)
    List<Appointment> findProposalsOverlappingForStaff(@Param("staffIds") Collection<Long> staffIds,
                                                       @Param("from") LocalDateTime from,
                                                       @Param("to") LocalDateTime to,
                                                       @Param("statuses") Collection<AppointmentStatus> statuses);


    /** Süresi dolmuş önerileri kilitleyerek bulur (o sırada gelen müşteri yanıtını ezmemek için). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select a from Appointment a
            where a.proposedStartTime is not null
              and a.proposalExpiresAt <= :now
            """)
    List<Appointment> findExpiredProposals(@Param("now") LocalDateTime now);

    /** İleri tarihli randevu sayısı (hesap silme uyarısı): işletmenin tümü. */
    long countByBusiness_IdAndStatusInAndStartTimeAfter(Long businessId, Collection<AppointmentStatus> statuses, LocalDateTime after);
    /** İleri tarihli randevu sayısı: tek personel. */
    long countByStaff_IdAndStatusInAndStartTimeAfter(Long staffId, Collection<AppointmentStatus> statuses, LocalDateTime after);

    /** Müşteri listesi ve analizi: işletmenin (isteğe bağlı tek personelin) telefonlu tüm randevuları. */
    @Query("""
            select a from Appointment a
            where a.business.id = :businessId
              and (:staffId is null or a.staff.id = :staffId)
              and a.customerPhone is not null
            order by a.startTime desc
            """)
    List<Appointment> findForCustomerDirectory(@Param("businessId") Long businessId,
                                               @Param("staffId") Long staffId);

    /** Tek müşterinin detay ekranı: personel ve hizmetlerle tek sorguda, en yeniden eskiye. */
    @Query("""
            select distinct a from Appointment a
            join fetch a.staff s
            left join fetch a.services
            where a.business.id = :businessId
              and (:staffId is null or s.id = :staffId)
              and a.customerPhone = :phone
            order by a.startTime desc
            """)
    List<Appointment> findForCustomerDetail(@Param("businessId") Long businessId,
                                            @Param("staffId") Long staffId,
                                            @Param("phone") String phone);
}
