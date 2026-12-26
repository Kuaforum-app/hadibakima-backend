package com.bunyaminbanazili.berberrandevusistemi.repository;

import com.bunyaminbanazili.berberrandevusistemi.entity.CardSubscription;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface CardSubscriptionRepository extends JpaRepository<CardSubscription, Long> {

    Optional<CardSubscription> findByFormToken(String formToken);

    Optional<CardSubscription> findByCardToken(String cardToken);

    Optional<CardSubscription> findBySubscriptionRef(String subscriptionRef);

    List<CardSubscription> findByBusinessIdOrderByIdDesc(Long businessId);

    /** Kartı gerçekten bağlanmış kayıtlar (doldurulmamış formlar hariç); yönetici listesi için tek sorgu. */
    List<CardSubscription> findBySubscriptionRefIsNotNullAndBusinessIdIsNotNull();

    /** İptal edilmemiş (yürüyen) aboneliklerin id'leri. */
    @Query("""
            select c.id from CardSubscription c
            where c.status <> com.bunyaminbanazili.berberrandevusistemi.enums.CardSubscriptionStatus.CANCELED
            order by c.id asc
            """)
    List<Long> findOpenIds();

    /** İşletmenin iptal edilebilir (iptal istenmemiş, bitmemiş) aboneliklerinin id'leri. */
    @Query("""
            select c.id from CardSubscription c
            where c.businessId = :businessId
              and c.status <> com.bunyaminbanazili.berberrandevusistemi.enums.CardSubscriptionStatus.CANCELED
              and c.cancelRequestedAt is null
            order by c.id asc
            """)
    List<Long> findCancelableIds(@Param("businessId") Long businessId);

    /** Verilen aboneliklere iptal isteği zamanı yazar. */
    @Modifying
    @Query("update CardSubscription c set c.cancelRequestedAt = :now where c.id in :ids")
    int requestCancel(@Param("ids") List<Long> ids, @Param("now") LocalDateTime now);

    /** Günde bir çekim denemesi hakkı; 1 dönerse hak alındı. O sırada iptal istenmişse verilmez: iptal edenden çekilmez. */
    @Modifying
    @Query("""
            update CardSubscription c set c.lastAttemptOn = :today
            where c.id = :id and c.cancelRequestedAt is null
              and (c.lastAttemptOn is null or c.lastAttemptOn < :today)
            """)
    int claimAttempt(@Param("id") Long id, @Param("today") LocalDate today);
}
