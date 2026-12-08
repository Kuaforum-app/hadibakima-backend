package com.bunyaminbanazili.berberrandevusistemi.repository;

import com.bunyaminbanazili.berberrandevusistemi.entity.MediaTag;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface MediaTagRepository extends JpaRepository<MediaTag, MediaTag.Key> {

    List<MediaTag> findByBusinessId(Long businessId);

    Optional<MediaTag> findByBusinessIdAndUrl(Long businessId, String url);

    @Modifying
    @Query("delete from MediaTag t where t.businessId = :businessId and t.url in :urls")
    void deleteByBusinessIdAndUrlIn(@Param("businessId") Long businessId, @Param("urls") Collection<String> urls);

    @Modifying
    @Query("delete from MediaTag t where t.businessId = :businessId")
    void deleteByBusinessId(@Param("businessId") Long businessId);
}
