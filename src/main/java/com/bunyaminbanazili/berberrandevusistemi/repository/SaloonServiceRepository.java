package com.bunyaminbanazili.berberrandevusistemi.repository;

import com.bunyaminbanazili.berberrandevusistemi.entity.SaloonService;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SaloonServiceRepository extends JpaRepository<SaloonService, Long> {

    List<SaloonService> findByBusinessIdOrderBySortOrderAscIdAsc(Long businessId);

    List<SaloonService> findByBusinessIdAndActiveTrueOrderBySortOrderAscIdAsc(Long businessId);

    List<SaloonService> findByBusinessIdAndIdIn(Long businessId, Collection<Long> ids);

    Optional<SaloonService> findByIdAndBusinessId(Long id, Long businessId);

    boolean existsByBusinessIdAndNameIgnoreCase(Long businessId, String name);

    long countByBusinessIdAndActiveTrue(Long businessId);

    Optional<SaloonService> findByBusinessIdAndNameIgnoreCase(Long businessId, String name);

    /** İşletmenin, verilen hizmeti içeren aktif paketleri. */
    @Query("select s from SaloonService s join s.includedServiceIds part where s.business.id = :businessId and s.active = true and part = :partId order by s.sortOrder, s.id")
    List<SaloonService> findActiveCombosIncluding(@Param("businessId") Long businessId, @Param("partId") Long partId);

    @Query("select s.imageUrl from SaloonService s where s.business.id = :businessId and s.imageUrl is not null")
    List<String> findImageUrlsByBusinessId(@Param("businessId") Long businessId);
}
