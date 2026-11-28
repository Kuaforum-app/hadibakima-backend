package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.SaloonService;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException;
import com.bunyaminbanazili.berberrandevusistemi.exception.ResourceAlreadyExistsException;
import com.bunyaminbanazili.berberrandevusistemi.exception.ResourceNotFoundException;
import com.bunyaminbanazili.berberrandevusistemi.mapper.DtoMapper;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.SaloonServiceRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.StaffRepository;
import com.bunyaminbanazili.berberrandevusistemi.request.ServiceRequest;
import com.bunyaminbanazili.berberrandevusistemi.response.ServiceResponse;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** İşletmenin hizmet listesi (adı, fiyatı, süresi işletmeye özel). */
@Service
public class CatalogService {

    private final SaloonServiceRepository serviceRepository;
    private final BusinessRepository businessRepository;
    private final StaffRepository staffRepository;
    private final DtoMapper mapper;

    public CatalogService(SaloonServiceRepository serviceRepository, BusinessRepository businessRepository,
                          StaffRepository staffRepository, DtoMapper mapper) {
        this.serviceRepository = serviceRepository;
        this.businessRepository = businessRepository;
        this.staffRepository = staffRepository;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public List<ServiceResponse> list(CustomUserDetails user, boolean includeInactive) {
        List<SaloonService> list = includeInactive
                ? serviceRepository.findByBusinessIdOrderBySortOrderAscIdAsc(user.getBusinessId())
                : serviceRepository.findByBusinessIdAndActiveTrueOrderBySortOrderAscIdAsc(user.getBusinessId());
        return list.stream().map(mapper::toService).toList();
    }

    /** Yeni hizmet tüm aktif berberlere otomatik atanır (berber istemezse kendi listesinden çıkarır). Aynı adlı pasif hizmet varsa yeniden aktif edilir. */
    @Transactional
    public ServiceResponse create(CustomUserDetails user, ServiceRequest r) {
        Business b = businessRepository.findById(user.getBusinessId())
                .orElseThrow(() -> new ResourceNotFoundException("İşletme bulunamadı"));
        String name = r.name().trim();
        Optional<SaloonService> existing = serviceRepository.findByBusinessIdAndNameIgnoreCase(b.getId(), name);
        if (existing.isPresent()) {
            SaloonService s = existing.get();
            if (s.isActive()) {
                throw new ResourceAlreadyExistsException("Bu isimde bir hizmetiniz zaten var");
            }
            apply(s, r, name, b.getId());
            s.setActive(true);
            for (Staff staff : staffRepository.findByBusinessIdAndActiveTrueOrderBySortOrderAscIdAsc(b.getId())) {
                staff.getServices().add(s);
            }
            return mapper.toService(s);
        }
        SaloonService s = new SaloonService();
        s.setBusiness(b);
        apply(s, r, name, b.getId());
        SaloonService saved = serviceRepository.save(s);
        for (Staff staff : staffRepository.findByBusinessIdAndActiveTrueOrderBySortOrderAscIdAsc(b.getId())) {
            staff.getServices().add(saved);
        }
        return mapper.toService(saved);
    }

    @Transactional
    public ServiceResponse update(CustomUserDetails user, Long id, ServiceRequest r) {
        SaloonService s = find(user, id);
        String name = r.name().trim();
        if (!s.getName().equalsIgnoreCase(name)
                && serviceRepository.existsByBusinessIdAndNameIgnoreCase(user.getBusinessId(), name)) {
            throw new ResourceAlreadyExistsException("Bu isimde bir hizmetiniz zaten var");
        }
        apply(s, r, name, user.getBusinessId());
        return mapper.toService(s);
    }

    /** Silme = pasife alma. Geçmiş randevularda hizmet adı görünmeye devam eder. */
    @Transactional
    public void delete(CustomUserDetails user, Long id) {
        find(user, id).setActive(false);
    }

    private void apply(SaloonService s, ServiceRequest r, String name, Long businessId) {
        s.setName(name);
        s.setDescription(r.description());
        s.setPrice(r.price());
        s.setDurationMinutes(r.durationMinutes());
        if (r.sortOrder() != null) s.setSortOrder(r.sortOrder());
        if (r.active() != null) s.setActive(r.active());
        if (r.includesServiceIds() != null) {
            Set<Long> ids = new LinkedHashSet<>(r.includesServiceIds());
            if (s.getId() != null && ids.contains(s.getId())) throw new BadRequestException("Hizmet kendini içeremez");
            if (!ids.isEmpty() && serviceRepository.findByBusinessIdAndIdIn(businessId, ids).size() != ids.size())
                throw new BadRequestException("İçerilen hizmetlerden biri bulunamadı");
            s.getIncludedServiceIds().clear();
            s.getIncludedServiceIds().addAll(ids);
        }
    }

    private SaloonService find(CustomUserDetails user, Long id) {
        return serviceRepository.findByIdAndBusinessId(id, user.getBusinessId())
                .orElseThrow(() -> new ResourceNotFoundException("Hizmet bulunamadı"));
    }
}
