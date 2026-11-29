package com.bunyaminbanazili.berberrandevusistemi.repository;

import com.bunyaminbanazili.berberrandevusistemi.entity.BusinessNote;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BusinessNoteRepository extends JpaRepository<BusinessNote, Long> {

    List<BusinessNote> findByBusinessIdOrderByCreatedAtDescIdDesc(Long businessId);
}
