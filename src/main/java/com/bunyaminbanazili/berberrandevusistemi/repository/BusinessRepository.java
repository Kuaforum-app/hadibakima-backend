package com.bunyaminbanazili.berberrandevusistemi.repository;

import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface BusinessRepository extends JpaRepository<Business, Long> {

    Optional<Business> findBySlug(String slug);

    /** Site haritası: müşteriye açık işletmeler. */
    java.util.List<Business> findByActiveTrueAndPublishedTrueOrderByIdAsc();

    boolean existsBySlug(String slug);
}
