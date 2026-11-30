package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException;
import com.bunyaminbanazili.berberrandevusistemi.exception.ResourceAlreadyExistsException;
import com.bunyaminbanazili.berberrandevusistemi.exception.ResourceNotFoundException;
import com.bunyaminbanazili.berberrandevusistemi.mapper.DtoMapper;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessRepository;
import com.bunyaminbanazili.berberrandevusistemi.request.UpdateBusinessRequest;
import com.bunyaminbanazili.berberrandevusistemi.response.BusinessResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.UploadResponse;
import org.springframework.web.multipart.MultipartFile;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import com.bunyaminbanazili.berberrandevusistemi.util.MediaUrlPolicy;
import com.bunyaminbanazili.berberrandevusistemi.util.SlugUtil;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** İşletme sahibinin işletme profili (vitrin) ve QR kodu. */
@Service
public class BusinessService {

    private final BusinessRepository businessRepository;
    private final DtoMapper mapper;
    private final QrCodeService qrCodeService;
    private final FileStorageService fileStorageService;
    private final Clock clock;

    private static final int MAX_IMAGES = 60;
    private static final int MAX_VIDEOS = 20;

    public BusinessService(BusinessRepository businessRepository, DtoMapper mapper, QrCodeService qrCodeService,
                           FileStorageService fileStorageService, Clock clock) {
        this.businessRepository = businessRepository;
        this.mapper = mapper;
        this.qrCodeService = qrCodeService;
        this.fileStorageService = fileStorageService;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public BusinessResponse get(CustomUserDetails user) {
        return mapper.toBusiness(find(user));
    }

    @Transactional
    public BusinessResponse update(CustomUserDetails user, UpdateBusinessRequest r) {
        Business b = find(user);
        if (r.name() != null) b.setName(r.name().trim());
        // Kısa ad kalıcıdır: basılı QR kodlar ve paylaşılan linkler bu adrese gider (11 Kasım kararı).
        // Aynı değer gönderilirse sorun yok; farklıysa reddedilir.
        if (r.slug() != null && !r.slug().equals(b.getSlug())) {
            throw new BadRequestException("İşletme kısa adı değiştirilemez: basılı QR kodlarınız ve müşterilere giden linkler çalışmaz olur");
        }
        if (r.phoneNumber() != null) b.setPhoneNumber(r.phoneNumber().isBlank() ? null : r.phoneNumber().trim());
        if (r.address() != null) b.setAddress(r.address());
        if (r.bio() != null) b.setBio(r.bio());
        // Medya adresleri yalnız işletmenin kendi yüklediği dosyalar olabilir (MediaUrlPolicy)
        if (r.avatarUrl() != null) b.setAvatarUrl(MediaUrlPolicy.requireMedia(b.getId(), r.avatarUrl(), b.getAvatarUrl()));
        if (r.coverImageUrl() != null) b.setCoverImageUrl(MediaUrlPolicy.requireMedia(b.getId(), r.coverImageUrl(), b.getCoverImageUrl()));
        if (r.coverColor() != null) b.setCoverColor(r.coverColor());
        if (r.instagramUrl() != null) b.setInstagramUrl(MediaUrlPolicy.requireInstagram(r.instagramUrl()));
        if (r.latitude() != null) b.setLatitude(r.latitude());
        if (r.longitude() != null) b.setLongitude(r.longitude());
        if (r.category() != null) b.setCategory(r.category());
        if (r.audience() != null) b.setAudience(r.audience());
        if (r.galleryImages() != null) {
            b.setGalleryImages(MediaUrlPolicy.requireMediaList(b.getId(), r.galleryImages(), b.getGalleryImages(), MAX_IMAGES, "Fotoğraf sayısı"));
        }
        if (r.videos() != null) {
            b.setVideos(MediaUrlPolicy.requireMediaList(b.getId(), r.videos(), b.getVideos(), MAX_VIDEOS, "Video sayısı"));
        }
        LocalTime start = r.workStartTime() != null ? r.workStartTime() : b.getWorkStartTime();
        LocalTime end = r.workEndTime() != null ? r.workEndTime() : b.getWorkEndTime();
        if (!end.isAfter(start)) throw new BadRequestException("Kapanış saati açılış saatinden sonra olmalı");
        b.setWorkStartTime(start);
        b.setWorkEndTime(end);
        if (r.closedDays() != null) b.setClosedDays(validateDays(r.closedDays()));
        return mapper.toBusiness(b);
    }

    /** Fotoğraf/video yükle: fotoğraflar galeriye, videolar video listesine eklenir. */
    @Transactional
    public BusinessResponse addMedia(CustomUserDetails user, List<MultipartFile> files) {
        Business b = find(user);
        if (files == null || files.isEmpty()) throw new BadRequestException("En az bir dosya seçmelisiniz");
        for (MultipartFile f : files) {
            UploadResponse up = fileStorageService.store(b.getId(), f);
            if ("VIDEO".equals(up.type())) {
                if (b.getVideos().size() >= MAX_VIDEOS) throw new BadRequestException("En fazla " + MAX_VIDEOS + " video eklenebilir");
                b.getVideos().add(up.url());
            } else {
                if (b.getGalleryImages().size() >= MAX_IMAGES) throw new BadRequestException("En fazla " + MAX_IMAGES + " fotoğraf eklenebilir");
                b.getGalleryImages().add(up.url());
            }
        }
        return mapper.toBusiness(b);
    }

    /** Galeriden veya videolardan bir öğeyi çıkar. */
    @Transactional
    public BusinessResponse removeMedia(CustomUserDetails user, String url) {
        Business b = find(user);
        boolean removed = b.getGalleryImages().remove(url) | b.getVideos().remove(url);
        if (!removed) throw new ResourceNotFoundException("Medya bulunamadı");
        // Dosya diskte kalmasın (yükle-kaldır döngüsüyle disk doldurulmasın). Profil ya da kapak olarak
        // hâlâ kullanılıyorsa silinmez; silme, kayıt kesinleştikten sonra yapılır.
        if (!url.equals(b.getAvatarUrl()) && !url.equals(b.getCoverImageUrl())) {
            Long businessId = b.getId();
            afterCommit(() -> fileStorageService.deleteOwnedByUrl(businessId, url));
        }
        return mapper.toBusiness(b);
    }

    @Transactional(readOnly = true)
    public byte[] qrPng(CustomUserDetails user, int size) {
        return qrCodeService.png(mapper.publicUrl(find(user).getSlug()), size);
    }

    /** Admin yeni işletme açarken: benzersiz slug üretir (usta-berber, usta-berber-2, ...). */
    public String uniqueSlug(String desired) {
        String base = SlugUtil.slugify(desired);
        String slug = base;
        int i = 2;
        while (businessRepository.existsBySlug(slug)) {
            slug = base + "-" + i++;
        }
        return slug;
    }

    /** Profil tamamlama kartını kapatır (tekrar çağrılırsa ilk tarih korunur). */
    @Transactional
    public void dismissProfileHint(CustomUserDetails user) {
        Business b = find(user);
        if (b.getProfileHintDismissedAt() == null) b.setProfileHintDismissedAt(LocalDateTime.now(clock));
    }

    public static Set<Integer> validateDays(Set<Integer> days) {
        for (Integer d : days) {
            if (d == null || d < 1 || d > 7) throw new BadRequestException("Gün değerleri 1 (Pzt) ile 7 (Paz) arasında olmalı");
        }
        return new HashSet<>(days);
    }

    private static void afterCommit(Runnable task) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    task.run();
                }
            });
        } else {
            task.run();
        }
    }

    private Business find(CustomUserDetails user) {
        return businessRepository.findById(user.getBusinessId())
                .orElseThrow(() -> new ResourceNotFoundException("İşletme bulunamadı"));
    }
}
