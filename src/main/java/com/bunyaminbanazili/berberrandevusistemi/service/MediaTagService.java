package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.entity.MediaTag;
import com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException;
import com.bunyaminbanazili.berberrandevusistemi.exception.ResourceNotFoundException;
import com.bunyaminbanazili.berberrandevusistemi.mapper.DtoMapper;
import com.bunyaminbanazili.berberrandevusistemi.repository.MediaTagRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.SaloonServiceRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessRepository;
import com.bunyaminbanazili.berberrandevusistemi.request.MediaTagRequest;
import com.bunyaminbanazili.berberrandevusistemi.response.BusinessResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.StaffProfileResponse;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;

/** Medya etiketleme işlemleri: personel portfolyo ve işletme galerisi/videoları için. */
@Service
public class MediaTagService {

    private final MediaTagRepository mediaTagRepository;
    private final SaloonServiceRepository serviceRepository;
    private final BusinessRepository businessRepository;
    private final PanelAccess access;
    private final DtoMapper mapper;
    private final Clock clock;

    public MediaTagService(MediaTagRepository mediaTagRepository, SaloonServiceRepository serviceRepository,
                           BusinessRepository businessRepository, PanelAccess access, DtoMapper mapper, Clock clock) {
        this.mediaTagRepository = mediaTagRepository;
        this.serviceRepository = serviceRepository;
        this.businessRepository = businessRepository;
        this.access = access;
        this.mapper = mapper;
        this.clock = clock;
    }

    /**
     * Etiketi uygular veya siler.
     * serviceId ve caption ikisi de null ise etiket silinir (varsa).
     * Aksi halde etiket oluşturulur/güncellenir.
     */
    private void apply(Long businessId, String url, Long serviceId, String caption, Set<Long> allowedServiceIds) {
        if (caption != null) {
            caption = caption.trim();
            if (caption.isEmpty()) caption = null;
            else if (caption.length() > 80) {
                throw new BadRequestException("Başlık en fazla 80 karakter olabilir");
            }
        }
        if (serviceId != null && !allowedServiceIds.contains(serviceId)) {
            throw new BadRequestException("Hizmet bulunamadı");
        }
        if (serviceId == null && caption == null) {
            mediaTagRepository.findByBusinessIdAndUrl(businessId, url).ifPresent(mediaTagRepository::delete);
            return;
        }
        MediaTag tag = new MediaTag(businessId, url, serviceId, caption, LocalDateTime.now(clock));
        mediaTagRepository.save(tag);
    }

    /** Personel kendi portfolyosundaki bir fotoğrafı etiketler. */
    @Transactional
    public StaffProfileResponse tagMyPortfolio(CustomUserDetails user, MediaTagRequest r) {
        var staff = access.currentStaff(user);
        if (!staff.getPortfolioImages().contains(r.url())) {
            throw new ResourceNotFoundException("Fotoğraf bulunamadı");
        }
        Set<Long> allowed = new HashSet<>();
        for (var svc : staff.getServices()) {
            if (svc.isActive()) allowed.add(svc.getId());
        }
        apply(staff.getBusiness().getId(), r.url(), r.serviceId(), r.caption(), allowed);
        return mapper.toStaffProfile(staff);
    }

    /** İşletme sahibi galerisindeki veya videolarındaki bir medyayı etiketler. */
    @Transactional
    public BusinessResponse tagBusinessMedia(CustomUserDetails user, MediaTagRequest r) {
        var business = businessRepository.findById(user.getBusinessId())
                .orElseThrow(() -> new ResourceNotFoundException("İşletme bulunamadı"));
        boolean exists = business.getGalleryImages().contains(r.url()) || business.getVideos().contains(r.url());
        if (!exists) {
            throw new ResourceNotFoundException("Medya bulunamadı");
        }
        Set<Long> allowed = new HashSet<>();
        for (var svc : serviceRepository.findByBusinessIdAndActiveTrueOrderBySortOrderAscIdAsc(business.getId())) {
            allowed.add(svc.getId());
        }
        apply(business.getId(), r.url(), r.serviceId(), r.caption(), allowed);
        return mapper.toBusiness(business);
    }
}
