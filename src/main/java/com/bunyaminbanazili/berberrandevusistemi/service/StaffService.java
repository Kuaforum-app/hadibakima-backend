package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.SaloonService;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.enums.StaffRole;
import com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException;
import com.bunyaminbanazili.berberrandevusistemi.exception.ResourceAlreadyExistsException;
import com.bunyaminbanazili.berberrandevusistemi.exception.ResourceNotFoundException;
import com.bunyaminbanazili.berberrandevusistemi.mapper.DtoMapper;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.SaloonServiceRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.StaffRepository;
import com.bunyaminbanazili.berberrandevusistemi.request.CreateStaffRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.UpdateMyProfileRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.UpdateStaffRequest;
import com.bunyaminbanazili.berberrandevusistemi.response.StaffProfileResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.StaffPublicResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.UploadResponse;
import org.springframework.web.multipart.MultipartFile;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import com.bunyaminbanazili.berberrandevusistemi.util.MediaUrlPolicy;
import com.bunyaminbanazili.berberrandevusistemi.util.StaffTitles;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.*;

/** Berber profili (kendi) ve çalışan yönetimi (sahip). */
@Service
public class StaffService {

    private final StaffRepository staffRepository;
    private final BusinessRepository businessRepository;
    private final SaloonServiceRepository serviceRepository;
    private final PanelAccess access;
    private final DtoMapper mapper;
    private final PasswordEncoder passwordEncoder;
    private final AppProperties props;
    private final FileStorageService fileStorageService;
    private final StaffDepartureService departure;
    /** Saat kaynağı enjekte edilir: testte sabitlenebilsin (CredentialsChangedAt hesabı dahil). */
    private final Clock clock;
    private final MediaCleanupService mediaCleanup;
    private final PlanGuard planGuard;

    private static final int MAX_PORTFOLIO = 60;
    private static final int MAX_PORTFOLIO_VIDEOS = 10;
    private static final long MAX_PORTFOLIO_VIDEO_BYTES = 30L * 1024 * 1024;
    private static final int MAX_CERTIFICATES = 20;

    public StaffService(StaffRepository staffRepository, BusinessRepository businessRepository,
                        SaloonServiceRepository serviceRepository, PanelAccess access, DtoMapper mapper,
                        PasswordEncoder passwordEncoder, AppProperties props, FileStorageService fileStorageService,
                        Clock clock, StaffDepartureService departure, MediaCleanupService mediaCleanup,
                        PlanGuard planGuard) {
        this.departure = departure;
        this.fileStorageService = fileStorageService;
        this.clock = clock;
        this.staffRepository = staffRepository;
        this.businessRepository = businessRepository;
        this.serviceRepository = serviceRepository;
        this.access = access;
        this.mapper = mapper;
        this.passwordEncoder = passwordEncoder;
        this.props = props;
        this.mediaCleanup = mediaCleanup;
        this.planGuard = planGuard;
    }

    // ---------- Berberin kendisi ----------

    @Transactional(readOnly = true)
    public StaffProfileResponse me(CustomUserDetails user) {
        return mapper.toStaffProfile(access.currentStaff(user));
    }

    @Transactional
    public StaffProfileResponse updateMe(CustomUserDetails user, UpdateMyProfileRequest r) {
        Staff s = access.currentStaff(user);
        List<String> before = new ArrayList<>();
        before.add(s.getAvatarUrl());
        before.addAll(s.getPortfolioImages());

        if (r.fullName() != null && !r.fullName().isBlank()) s.setFullName(r.fullName().trim());
        if (r.phoneNumber() != null) s.setPhoneNumber(r.phoneNumber().isBlank() ? null : r.phoneNumber().trim());
        if (r.title() != null) setTitle(s, r.title());
        if (r.bio() != null) s.setBio(r.bio());
        Long businessId = s.getBusiness().getId();
        if (r.avatarUrl() != null) s.setAvatarUrl(MediaUrlPolicy.requireMedia(businessId, r.avatarUrl(), s.getAvatarUrl()));
        if (r.experienceYears() != null) s.setExperienceYears(r.experienceYears());
        if (r.certificates() != null) {
            if (r.certificates().size() > MAX_CERTIFICATES) throw new BadRequestException("En fazla " + MAX_CERTIFICATES + " sertifika eklenebilir");
            for (String c : r.certificates()) {
                if (c == null || c.isBlank() || c.length() > 120) throw new BadRequestException("Sertifika adı 1-120 karakter olmalı");
            }
            s.setCertificates(new ArrayList<>(r.certificates()));
        }
        if (r.portfolioImages() != null) {
            boolean hasNewVideo = r.portfolioImages().stream()
                    .anyMatch(url -> !s.getPortfolioImages().contains(url) && PlanGuard.isVideoUrl(url));
            if (hasNewVideo) planGuard.requireVideo(s.getBusiness());
            s.setPortfolioImages(MediaUrlPolicy.requireMediaList(businessId, r.portfolioImages(), s.getPortfolioImages(), MAX_PORTFOLIO, "Portfolyo fotoğrafı"));
        }
        applyHours(s, r.workStartTime(), r.workEndTime(), r.useBusinessHours());
        if (r.offDays() != null) s.setOffDays(BusinessService.validateDays(r.offDays()));

        mediaCleanup.deleteIfUnused(s.getBusiness(), before);
        return mapper.toStaffProfile(s);
    }

    /** Berberin yaptığı hizmetleri seçmesi. */
    @Transactional
    public StaffProfileResponse updateMyServices(CustomUserDetails user, List<Long> serviceIds) {
        Staff s = access.currentStaff(user);
        s.setServices(resolveServices(s.getBusiness().getId(), serviceIds));
        return mapper.toStaffProfile(s);
    }

    /** Portfolyoya fotoğraf/video yükle ve ekle (video <=30 MB, en fazla 10). */
    @Transactional
    public StaffProfileResponse addPortfolio(CustomUserDetails user, List<MultipartFile> files) {
        Staff s = access.currentStaff(user);
        if (files == null || files.isEmpty()) throw new BadRequestException("En az bir dosya seçmelisiniz");
        if (s.getPortfolioImages().size() + files.size() > MAX_PORTFOLIO) {
            throw new BadRequestException("Portfolyoda en fazla " + MAX_PORTFOLIO + " öğe olabilir");
        }
        Long businessId = s.getBusiness().getId();
        for (MultipartFile f : files) {
            String ext = extensionOf(f);
            if (isVideoExtension(ext)) {
                planGuard.requireVideo(s.getBusiness());
                if (f.getSize() > MAX_PORTFOLIO_VIDEO_BYTES) {
                    throw new BadRequestException("Portfolyo videosu en fazla 30 MB olabilir");
                }
            }
            UploadResponse up = fileStorageService.store(businessId, f);
            if ("VIDEO".equals(up.type())) {
                long videoCount = s.getPortfolioImages().stream().filter(StaffService::isVideoUrl).count();
                if (videoCount >= MAX_PORTFOLIO_VIDEOS) {
                    fileStorageService.deleteOwnedByUrl(businessId, up.url());
                    throw new BadRequestException("Portfolyoda en fazla 10 video olabilir");
                }
            }
            s.getPortfolioImages().add(up.url());
        }
        return mapper.toStaffProfile(s);
    }

    @Transactional
    public StaffProfileResponse removePortfolio(CustomUserDetails user, String url) {
        Staff s = access.currentStaff(user);
        if (!s.getPortfolioImages().remove(url)) throw new ResourceNotFoundException("Medya bulunamadı");
        mediaCleanup.deleteIfUnused(s.getBusiness(), List.of(url));
        return mapper.toStaffProfile(s);
    }

    /** Müşteri tarafında gösterilen berber kartları (panelde atama listesi için de kullanılır). */
    @Transactional(readOnly = true)
    public List<StaffPublicResponse> listBrief(CustomUserDetails user) {
        var tags = mapper.tags(user.getBusinessId());
        return staffRepository.findByBusinessIdAndActiveTrueOrderBySortOrderAscIdAsc(user.getBusinessId())
                .stream().map(st -> mapper.toStaffPublic(st, tags)).toList();
    }

    // ---------- İşletme sahibi ----------

    @Transactional(readOnly = true)
    public List<StaffProfileResponse> listAll(CustomUserDetails user) {
        var tags = mapper.tags(user.getBusinessId());
        return staffRepository.findByBusinessIdOrderBySortOrderAscIdAsc(user.getBusinessId())
                .stream().map(st -> mapper.toStaffProfile(st, tags)).toList();
    }

    @Transactional
    public StaffProfileResponse create(CustomUserDetails user, CreateStaffRequest r) {
        Business b = businessRepository.findById(user.getBusinessId())
                .orElseThrow(() -> new ResourceNotFoundException("İşletme bulunamadı"));
        planGuard.requireStaffSlot(b);
        Staff s = newStaff(b, r.fullName(), r.email(), r.password(), r.phoneNumber(), StaffRole.STAFF);
        String t = StaffTitles.normalize(r.title(), false);
        s.setTitle(t == null || t.isEmpty() ? null : t);
        s.setSortOrder((int) staffRepository.countByBusinessId(b.getId()));
        s.setServices(r.serviceIds() == null || r.serviceIds().isEmpty()
                ? new HashSet<>(serviceRepository.findByBusinessIdAndActiveTrueOrderBySortOrderAscIdAsc(b.getId()))
                : resolveServices(b.getId(), r.serviceIds()));
        return mapper.toStaffProfile(staffRepository.save(s));
    }

    @Transactional
    public StaffProfileResponse update(CustomUserDetails user, Long staffId, UpdateStaffRequest r) {
        Staff s = staffRepository.findByIdAndBusinessId(staffId, user.getBusinessId())
                .orElseThrow(() -> new ResourceNotFoundException("Personel bulunamadı"));
        if (r.fullName() != null && !r.fullName().isBlank()) s.setFullName(r.fullName().trim());
        if (r.phoneNumber() != null) s.setPhoneNumber(r.phoneNumber().isBlank() ? null : r.phoneNumber().trim());
        if (r.title() != null) setTitle(s, r.title());
        if (s.getEmail() != null && s.getEmail().endsWith("@hadibakima.invalid")) {
            // Hesabını silmiş (anonimleştirilmiş) çalışan yeniden açılamaz ya da düzenlenemez; yeni davet gönderilir
            throw new BadRequestException("Bu personel hesabını sildi; yeniden eklemek için yeni davet gönderin");
        }
        if (r.active() != null) {
            if (!r.active() && s.isOwner()) throw new BadRequestException("İşletme sahibi pasife alınamaz");
            // Ayrılan çalışanın ileri randevuları sahipsiz kalmasın (M1): onaylı varsa durur, bekleyenler sahibe geçer
            if (!r.active() && s.isActive()) departure.release(s);
            if (r.active() && !s.isActive()) planGuard.requireStaffSlot(s.getBusiness());
            s.setActive(r.active());
        }
        applyHours(s, r.workStartTime(), r.workEndTime(), r.useBusinessHours());
        if (r.offDays() != null) s.setOffDays(BusinessService.validateDays(r.offDays()));
        if (r.serviceIds() != null) s.setServices(resolveServices(user.getBusinessId(), r.serviceIds()));
        if (r.sortOrder() != null) s.setSortOrder(r.sortOrder());
        if (r.newPassword() != null && !r.newPassword().isBlank()) {
            s.setPassword(passwordEncoder.encode(r.newPassword()));
            // Sahip şifreyi sıfırladı: çalışanın eski oturumları kapanır
            s.setCredentialsChangedAt(LocalDateTime.now(clock));
        }
        return mapper.toStaffProfile(s);
    }

    // ---------- Ortak ----------

    /** Yeni berber hesabı (sahip veya çalışan). E-posta tüm platformda benzersizdir. */
    public Staff newStaff(Business b, String fullName, String email, String password, String phone, StaffRole role) {
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        if (props.admin().isAdminEmail(normalized) || staffRepository.existsByEmailIgnoreCase(normalized)) {
            throw new ResourceAlreadyExistsException("Bu e-posta adresi zaten kullanılıyor");
        }
        Staff s = new Staff();
        s.setBusiness(b);
        s.setFullName(fullName.trim());
        s.setEmail(normalized);
        s.setPassword(passwordEncoder.encode(password));
        s.setPhoneNumber(phone == null || phone.isBlank() ? null : phone.trim());
        s.setRole(role);
        return s;
    }

    private void applyHours(Staff s, LocalTime start, LocalTime end, Boolean useBusinessHours) {
        if (Boolean.TRUE.equals(useBusinessHours)) {
            s.setWorkStartTime(null);
            s.setWorkEndTime(null);
            return;
        }
        if (start == null && end == null) return;
        LocalTime newStart = start != null ? start
                : (s.getWorkStartTime() != null ? s.getWorkStartTime() : s.getBusiness().getWorkStartTime());
        LocalTime newEnd = end != null ? end
                : (s.getWorkEndTime() != null ? s.getWorkEndTime() : s.getBusiness().getWorkEndTime());
        if (!newEnd.isAfter(newStart)) throw new BadRequestException("Bitiş saati başlangıçtan sonra olmalı");
        // Çalışan saati işletme saatinin içinde olmalı (M9)
        LocalTime bizStart = s.getBusiness().getWorkStartTime();
        LocalTime bizEnd = s.getBusiness().getWorkEndTime();
        if ((bizStart != null && newStart.isBefore(bizStart)) || (bizEnd != null && newEnd.isAfter(bizEnd))) {
            throw new BadRequestException("Çalışma saati işletme saatinin (" + bizStart + " – " + bizEnd + ") içinde olmalı");
        }
        s.setWorkStartTime(newStart);
        s.setWorkEndTime(newEnd);
    }

    private Set<SaloonService> resolveServices(Long businessId, List<Long> ids) {
        Set<Long> unique = new HashSet<>(ids);
        List<SaloonService> found = serviceRepository.findByBusinessIdAndIdIn(businessId, unique);
        if (found.size() != unique.size()) throw new BadRequestException("Seçilen hizmetlerden biri bulunamadı");
        return new HashSet<>(found);
    }

    private static String extensionOf(MultipartFile f) {
        String original = f.getOriginalFilename() == null ? "" : f.getOriginalFilename();
        int dot = original.lastIndexOf('.');
        return dot >= 0 ? original.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
    }

    private static boolean isVideoExtension(String ext) {
        return "mp4".equals(ext) || "mov".equals(ext) || "webm".equals(ext) || "m4v".equals(ext);
    }

    private static boolean isVideoUrl(String url) {
        if (url == null) return false;
        String lower = url.toLowerCase(Locale.ROOT);
        return lower.endsWith(".mp4") || lower.endsWith(".mov") || lower.endsWith(".webm") || lower.endsWith(".m4v");
    }

    /** Listeden ünvan; listede olmayan eski ünvan aynen geri gelirse dokunulmaz (eski kayıtlar düzenlenebilsin). */
    private static void setTitle(Staff s, String title) {
        if (title.trim().equals(s.getTitle())) return;
        String t = StaffTitles.normalize(title, s.isOwner());
        s.setTitle(t.isEmpty() ? null : t);
    }
}
