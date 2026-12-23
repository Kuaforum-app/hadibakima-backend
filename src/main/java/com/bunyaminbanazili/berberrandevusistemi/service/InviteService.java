package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.account.AccountCodeService;
import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.entity.StaffInvite;
import com.bunyaminbanazili.berberrandevusistemi.enums.CodePurpose;
import com.bunyaminbanazili.berberrandevusistemi.enums.StaffRole;
import com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException;
import com.bunyaminbanazili.berberrandevusistemi.exception.ResourceNotFoundException;
import com.bunyaminbanazili.berberrandevusistemi.notification.NotificationService;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.SaloonServiceRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.StaffInviteRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.StaffRepository;
import com.bunyaminbanazili.berberrandevusistemi.request.JoinWithInviteRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.LoginRequest;
import com.bunyaminbanazili.berberrandevusistemi.response.AuthResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.InvitePreviewResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.InviteResponse;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import com.bunyaminbanazili.berberrandevusistemi.security.InviteCodeCipher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

/**
 * Çalışan davetleri. Sahip kod üretir ve paylaşır; berber uygulamada kodu girip kendi ad/e-posta/şifresiyle
 * hesap açar, hesap doğrudan o işletmeye STAFF olarak bağlanır. Kod tek kullanımlık, 7 gün geçerli.
 */
@Service
public class InviteService {

    /** Karışabilecek harfler yok (0/O, 1/I/L). 31^6 ≈ 887 milyon olasılık + hız sınırı. */
    private static final String ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    private static final int CODE_LENGTH = 6;
    private static final int VALID_DAYS = 7;
    private static final int MAX_PENDING = 20;
    private static final String INVALID = "Davet kodu geçersiz ya da süresi dolmuş. İşletmeden yeni kod isteyin.";

    private final SecureRandom random = new SecureRandom();
    private final StaffInviteRepository invites;
    private final BusinessRepository businessRepository;
    private final StaffRepository staffRepository;
    private final SaloonServiceRepository serviceRepository;
    private final StaffService staffService;
    private final AuthService authService;
    private final AccountCodeService codes;
    private final NotificationService notifications;
    private final AppProperties props;
    private final Clock clock;
    private final InviteCodeCipher cipher;
    private final PlanGuard planGuard;

    public InviteService(StaffInviteRepository invites, BusinessRepository businessRepository,
                         StaffRepository staffRepository, SaloonServiceRepository serviceRepository,
                         StaffService staffService, AuthService authService, AccountCodeService codes,
                         NotificationService notifications, AppProperties props, Clock clock,
                         InviteCodeCipher cipher, PlanGuard planGuard) {
        this.invites = invites;
        this.businessRepository = businessRepository;
        this.staffRepository = staffRepository;
        this.serviceRepository = serviceRepository;
        this.staffService = staffService;
        this.authService = authService;
        this.codes = codes;
        this.notifications = notifications;
        this.props = props;
        this.clock = clock;
        this.cipher = cipher;
        this.planGuard = planGuard;
    }

    // ------------------------------------------------------------------ sahip

    @Transactional
    public InviteResponse create(CustomUserDetails user, String fullName) {
        Business b = businessRepository.findById(user.getBusinessId())
                .orElseThrow(() -> new ResourceNotFoundException("İşletme bulunamadı"));
        LocalDateTime now = LocalDateTime.now(clock);
        if (invites.findPending(b.getId(), now).size() >= MAX_PENDING) {
            throw new BadRequestException("Çok fazla bekleyen davet var. Kullanılmayanları iptal edip tekrar deneyin.");
        }
        StaffInvite i = new StaffInvite();
        i.setBusiness(b);
        String code = newCode();
        i.setCodeHash(cipher.hash(code));
        i.setCodeEnc(cipher.encrypt(code));
        i.setFullName(fullName == null || fullName.isBlank() ? null : fullName.trim());
        i.setCreatedAt(now);
        i.setExpiresAt(now.plusDays(VALID_DAYS));
        // Kod yalnız bu yanıtta düz metin döner; sonraki listelerde şifreli kayıttan çözülür.
        return toResponse(invites.save(i), code);
    }

    @Transactional(readOnly = true)
    public List<InviteResponse> listPending(CustomUserDetails user) {
        return invites.findPending(user.getBusinessId(), LocalDateTime.now(clock)).stream()
                .map(i -> toResponse(i, null)).toList();
    }

    @Transactional
    public void cancel(CustomUserDetails user, Long id) {
        StaffInvite i = invites.findByIdAndBusinessId(id, user.getBusinessId())
                .orElseThrow(() -> new ResourceNotFoundException("Davet bulunamadı"));
        if (i.getUsedAt() != null) throw new BadRequestException("Bu davet zaten kullanıldı");
        if (i.getCanceledAt() == null) i.setCanceledAt(LocalDateTime.now(clock));
    }

    // ------------------------------------------------------------------ berber (giriş yok)

    @Transactional(readOnly = true)
    public InvitePreviewResponse preview(String rawCode) {
        StaffInvite i = usable(rawCode, false);
        Business b = i.getBusiness();
        return new InvitePreviewResponse(codeOf(i), b.getName(), b.getAvatarUrl(), i.getFullName());
    }

    /** Hesabı açar, işletmeye bağlar, daveti kapatır ve giriş yapılmış oturum döner. */
    @Transactional
    public AuthResponse join(JoinWithInviteRequest r) {
        StaffInvite i = usable(r.code(), true);
        Business b = i.getBusiness();
        planGuard.requireStaffSlot(b);
        Staff s = staffService.newStaff(b, r.fullName(), r.email(), r.password(), r.phoneNumber(), StaffRole.STAFF);
        s.setTitle("Personel");
        s.setSortOrder((int) staffRepository.countByBusinessId(b.getId()));
        // Başlangıçta işletmenin tüm hizmetlerini verir; berber profilinden düzenler
        s.setServices(new HashSet<>(serviceRepository.findByBusinessIdAndActiveTrueOrderBySortOrderAscIdAsc(b.getId())));
        staffRepository.save(s);
        b.getStaff().add(s);

        i.setUsedAt(LocalDateTime.now(clock));
        i.setUsedBy(s);

        if (props.emailVerificationRequired()) {
            // E-posta adresi doğru mu: kod gider, uygulamada "e-postanı doğrula" kartı çıkar (şifremi unuttum için gerekli)
            codes.issueAndSend(s, CodePurpose.EMAIL_VERIFY);
        } else {
            authService.markVerified(s);
        }
        notifications.staffJoined(s);
        return authService.login(new LoginRequest(s.getEmail(), r.password()));
    }

    // ------------------------------------------------------------------ yardımcılar

    private StaffInvite usable(String rawCode, boolean forUpdate) {
        String code = normalize(rawCode);
        StaffInvite i = code.length() == CODE_LENGTH
                ? (forUpdate ? invites.findByCodeHashForUpdate(cipher.hash(code)) : invites.findByCodeHash(cipher.hash(code))).orElse(null)
                : null;
        if (i == null || !i.isUsable(LocalDateTime.now(clock)) || !i.getBusiness().isActive()) {
            throw new ResourceNotFoundException(INVALID);
        }
        return i;
    }

    /** "k7m-42p", "K7M 42P" → "K7M42P" */
    static String normalize(String raw) {
        return raw == null ? "" : raw.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
    }

    static String display(String code) {
        return code.length() == CODE_LENGTH ? code.substring(0, 3) + "-" + code.substring(3) : code;
    }

    private String newCode() {
        for (int attempt = 0; attempt < 20; attempt++) {
            StringBuilder sb = new StringBuilder(CODE_LENGTH);
            for (int k = 0; k < CODE_LENGTH; k++) sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
            String c = sb.toString();
            if (!invites.existsByCodeHash(cipher.hash(c))) return c;
        }
        throw new IllegalStateException("Davet kodu üretilemedi");
    }

    /** Kayıttaki şifreli kodu çözer; anahtar değişmişse null (kod gösterilemez, sahip yenisini üretir). */
    private String codeOf(StaffInvite i) {
        return cipher.decrypt(i.getCodeEnc());
    }

    private InviteResponse toResponse(StaffInvite i, String plainCode) {
        String code = plainCode != null ? plainCode : codeOf(i);
        String base = props.publicBaseUrl() == null ? "" : props.publicBaseUrl().replaceAll("/$", "");
        String displayCode = code == null ? null : display(code);
        String link = displayCode == null ? null : base + "/davet/" + displayCode;
        return new InviteResponse(i.getId(), code, displayCode, i.getFullName(), link,
                i.getCreatedAt(), i.getExpiresAt());
    }
}
