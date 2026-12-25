package com.bunyaminbanazili.berberrandevusistemi.repository;

import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.response.PublicBusinessListItem;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface BusinessRepository extends JpaRepository<Business, Long> {

    Optional<Business> findBySlug(String slug);

    /** Süre uzatma aynı anda iki yerden yapılmasın (satır kilidi). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Business b where b.id = :id")
    Optional<Business> findByIdForUpdate(@Param("id") Long id);

    /** Site haritası: müşteriye açık işletmeler. */
    java.util.List<Business> findByActiveTrueAndPublishedTrueOrderByIdAsc();

    boolean existsBySlug(String slug);

    /** Paket bitiş günü verilen günlerden biri olan aktif işletmeler (paket bitiş uyarısı). */
    List<Business> findByActiveTrueAndSubscriptionEndsAtIn(Collection<LocalDate> days);

    @Query("""
            select new com.bunyaminbanazili.berberrandevusistemi.response.PublicBusinessListItem(
                b.name, b.slug, b.avatarUrl, b.coverImageUrl, b.address, b.latitude, b.longitude, b.category, b.audience)
            from Business b
            where b.active = true and b.published = true
              and b.subscriptionEndsAt is not null and b.subscriptionEndsAt >= :today
              and (:includeTrial = true or b.trial = false)
            """)
    List<PublicBusinessListItem> findDirectory(@Param("today") LocalDate today, @Param("includeTrial") boolean includeTrial);
}
