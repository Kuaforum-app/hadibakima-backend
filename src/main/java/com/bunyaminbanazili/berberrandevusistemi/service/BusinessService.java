package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException;
import com.bunyaminbanazili.berberrandevusistemi.exception.ResourceAlreadyExistsException;
import com.bunyaminbanazili.berberrandevusistemi.exception.ResourceNotFoundException;
import com.bunyaminbanazili.berberrandevusistemi.mapper.DtoMapper;
import com.bunyaminbanazili.berberrandevusistemi.notification.NotificationService;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessRepository;
import com.bunyaminbanazili.berberrandevusistemi.request.UpdateBusinessRequest;
import com.bunyaminbanazili.berberrandevusistemi.response.BusinessResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.UploadResponse;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import com.bunyaminbanazili.berberrandevusistemi.service.AdminAuditService;
import com.bunyaminbanazili.berberrandevusistemi.util.MediaUrlPolicy;
import com.bunyaminbanazili.berberrandevusistemi.util.SlugUtil;
import com.bunyaminbanazili.berberrandevusistemi.repository.MediaTagRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** İşletme sahibinin işletme profili (vitrin) ve QR kodu. */
@Service
public class BusinessService {

    private final BusinessRepository businessRepository;
    private final DtoMapper mapper;
    private final QrCodeService qrCodeService;
    private final FileStorageService fileStorageService;
    private final Clock clock;
    private final AdminAuditService auditService;
    private final NotificationService notifications;
    private final MediaCleanupService mediaCleanup;
    private final MediaTagRepository mediaTagRepository;

    private static final int MAX_IMAGES = 60;
    private static final int MAX_VIDEOS = 20;

    public BusinessService(BusinessRepository businessRepository, DtoMapper mapper, QrCodeService qrCodeService,
                           FileStorageService fileStorageService, Clock clock,
                           AdminAuditService auditService, NotificationService notifications,
                           MediaCleanupService mediaCleanup, MediaTagRepository mediaTagRepository) {
        this.businessRepository = businessRepository;
        this.mapper = mapper;
        this.qrCodeService = qrCodeService;
        this.fileStorageService = fileStorageService;
        this.clock = clock;
        this.auditService = auditService;
        this.notifications = notifications;
        this.mediaCleanup = mediaCleanup;
        this.mediaTagRepository = mediaTagRepository;
    }

    @Transactional(readOnly = true)
    public BusinessResponse get(CustomUserDetails user) {
        return mapper.toBusiness(find(user));
    }

    @Transactional
    public BusinessResponse update(CustomUserDetails user, UpdateBusinessRequest r) {
        Business b = find(user);
        apply(b, r);
        return mapper.toBusiness(b);
    }

    /** Fotoğraf/video yükle: fotoğraflar galeriye, videolar video listesine eklenir. */
    @Transactional
    public BusinessResponse addMedia(CustomUserDetails user, List<MultipartFile> files) {
        Business b = find(user);
        addFiles(b, files);
        return mapper.toBusiness(b);
    }

    /** Galeriden veya videolardan bir öğeyi çıkar. */
    @Transactional
    public BusinessResponse removeMedia(CustomUserDetails user, String url) {
        Business b = find(user);
        removeFile(b, url);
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

    // ---------- Admin metotları ----------

    @Transactional(readOnly = true)
    public BusinessResponse adminGet(Long businessId) {
        return mapper.toBusiness(findById(businessId));
    }

    @Transactional
    public BusinessResponse adminUpdate(String actor, Long businessId, UpdateBusinessRequest r) {
        Business b = findById(businessId);
        BusinessResponse before = mapper.toBusiness(b);
        apply(b, r);
        BusinessResponse after = mapper.toBusiness(b);

        List<String> labels = new ArrayList<>();
        List<String> details = new ArrayList<>();

        if (!Objects.equals(before.name(), after.name())) {
            labels.add("ad");
            details.add("ad: " + before.name() + " → " + after.name());
        }
        if (!Objects.equals(before.phoneNumber(), after.phoneNumber())) {
            labels.add("telefon");
            details.add("telefon değişti");
        }
        if (!Objects.equals(before.address(), after.address())) {
            labels.add("adres");
            details.add("adres değişti");
        }
        if (!Objects.equals(before.bio(), after.bio())) {
            labels.add("hakkında");
            details.add("hakkında değişti");
        }
        if (!Objects.equals(before.category(), after.category())) {
            labels.add("kategori");
            details.add("kategori: " + before.category() + " → " + after.category());
        } else if (!Objects.equals(before.audience(), after.audience())) {
            labels.add("kategori");
            details.add("kategori: " + before.audience() + " → " + after.audience());
        }
        if (!Objects.equals(before.instagramUrl(), after.instagramUrl())) {
            labels.add("Instagram");
            details.add("Instagram değişti");
        }
        if (!Objects.equals(before.latitude(), after.latitude()) || !Objects.equals(before.longitude(), after.longitude())) {
            labels.add("konum");
            details.add("konum değişti");
        }
        if (!Objects.equals(before.avatarUrl(), after.avatarUrl())) {
            labels.add("logo");
            details.add("logo değişti");
        }
        if (!Objects.equals(before.coverImageUrl(), after.coverImageUrl()) || !Objects.equals(before.coverColor(), after.coverColor())) {
            labels.add("kapak");
            details.add("kapak değişti");
        }
        if (!Objects.equals(before.galleryImages(), after.galleryImages()) || !Objects.equals(before.videos(), after.videos())) {
            labels.add("fotoğraflar");
            details.add("fotoğraflar değişti");
        }
        if (!Objects.equals(before.workStartTime(), after.workStartTime()) || !Objects.equals(before.workEndTime(), after.workEndTime())) {
            labels.add("çalışma saatleri");
            String beforeTime = (before.workStartTime() != null ? before.workStartTime().toString() : "") + "-" + (before.workEndTime() != null ? before.workEndTime().toString() : "");
            String afterTime = (after.workStartTime() != null ? after.workStartTime().toString() : "") + "-" + (after.workEndTime() != null ? after.workEndTime().toString() : "");
            details.add("çalışma saatleri: " + beforeTime + " → " + afterTime);
        }
        if (!Objects.equals(before.closedDays(), after.closedDays())) {
            labels.add("kapalı günler");
            details.add("kapalı günler değişti");
        }

        if (!labels.isEmpty()) {
            auditService.log(actor, b, "PROFIL_DUZENLENDI", String.join("; ", details));
            notifications.adminProfileEdited(b, labels);
        }
        return after;
    }

    @Transactional
    public BusinessResponse adminAddMedia(String actor, Long businessId, List<MultipartFile> files) {
        Business b = findById(businessId);
        addFiles(b, files);
        auditService.log(actor, b, "FOTO_YUKLENDI", files.size() + " dosya");
        notifications.adminProfileEdited(b, List.of("fotoğraflar"));
        return mapper.toBusiness(b);
    }

    @Transactional
    public BusinessResponse adminRemoveMedia(String actor, Long businessId, String url) {
        Business b = findById(businessId);
        removeFile(b, url);
        auditService.log(actor, b, "MEDYA_SILINDI", url);
        notifications.adminProfileEdited(b, List.of("fotoğraflar"));
        return mapper.toBusiness(b);
    }

    // ---------- Private yardımcı metotlar ----------

    private void apply(Business b, UpdateBusinessRequest r) {
        List<String> before = new ArrayList<>();
        before.add(b.getAvatarUrl());
        before.add(b.getCoverImageUrl());
        before.addAll(b.getGalleryImages());
        before.addAll(b.getVideos());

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
            Set<String> oldUrls = new HashSet<>(b.getGalleryImages());
            b.setGalleryImages(MediaUrlPolicy.requireMediaList(b.getId(), r.galleryImages(), b.getGalleryImages(), MAX_IMAGES, "Fotoğraf sayısı"));
            Set<String> newUrls = new HashSet<>(b.getGalleryImages());
            oldUrls.removeAll(newUrls);
            if (!oldUrls.isEmpty()) {
                mediaTagRepository.deleteByBusinessIdAndUrlIn(b.getId(), oldUrls);
            }
        }
        if (r.videos() != null) {
            Set<String> oldUrls = new HashSet<>(b.getVideos());
            b.setVideos(MediaUrlPolicy.requireMediaList(b.getId(), r.videos(), b.getVideos(), MAX_VIDEOS, "Video sayısı"));
            Set<String> newUrls = new HashSet<>(b.getVideos());
            oldUrls.removeAll(newUrls);
            if (!oldUrls.isEmpty()) {
                mediaTagRepository.deleteByBusinessIdAndUrlIn(b.getId(), oldUrls);
            }
        }
        LocalTime start = r.workStartTime() != null ? r.workStartTime() : b.getWorkStartTime();
        LocalTime end = r.workEndTime() != null ? r.workEndTime() : b.getWorkEndTime();
        if (!end.isAfter(start)) throw new BadRequestException("Kapanış saati açılış saatinden sonra olmalı");
        b.setWorkStartTime(start);
        b.setWorkEndTime(end);
        if (r.closedDays() != null) b.setClosedDays(validateDays(r.closedDays()));

        mediaCleanup.deleteIfUnused(b, before);
    }

    private void addFiles(Business b, List<MultipartFile> files) {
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
    }

    private void removeFile(Business b, String url) {
        boolean removed = b.getGalleryImages().remove(url) | b.getVideos().remove(url);
        if (!removed) throw new ResourceNotFoundException("Medya bulunamadı");
        mediaTagRepository.deleteByBusinessIdAndUrlIn(b.getId(), List.of(url));
        mediaCleanup.deleteIfUnused(b, List.of(url));
    }

    public static Set<Integer> validateDays(Set<Integer> days) {
        for (Integer d : days) {
            if (d == null || d < 1 || d > 7) throw new BadRequestException("Gün değerleri 1 (Pzt) ile 7 (Paz) arasında olmalı");
        }
        return new HashSet<>(days);
    }

    private Business find(CustomUserDetails user) {
        return businessRepository.findById(user.getBusinessId())
                .orElseThrow(() -> new ResourceNotFoundException("İşletme bulunamadı"));
    }

    private Business findById(Long id) {
        return businessRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("İşletme bulunamadı"));
    }
}
