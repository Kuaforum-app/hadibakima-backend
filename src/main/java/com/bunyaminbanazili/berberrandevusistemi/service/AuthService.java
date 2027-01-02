package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.account.AccountCodeService;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.CardSubscription;
import com.bunyaminbanazili.berberrandevusistemi.enums.CodePurpose;
import com.bunyaminbanazili.berberrandevusistemi.exception.TooManyRequestsException;
import com.bunyaminbanazili.berberrandevusistemi.repository.CardSubscriptionRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.SaloonServiceRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.StaffRepository;
import com.bunyaminbanazili.berberrandevusistemi.request.ResetPasswordRequest;
import com.bunyaminbanazili.berberrandevusistemi.security.AdminTotpService;
import com.bunyaminbanazili.berberrandevusistemi.exception.TotpRequiredException;
import com.bunyaminbanazili.berberrandevusistemi.request.VerifyResetCodeRequest;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException;
import com.bunyaminbanazili.berberrandevusistemi.request.ChangePasswordRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.LoginRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.RegisterBusinessRequest;
import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.bunyaminbanazili.berberrandevusistemi.response.AuthResponse;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetailsService;
import com.bunyaminbanazili.berberrandevusistemi.security.JwtTokenProvider;
import com.bunyaminbanazili.berberrandevusistemi.security.LoginAttemptGuard;
import com.bunyaminbanazili.berberrandevusistemi.exception.ResourceAlreadyExistsException;
import com.bunyaminbanazili.berberrandevusistemi.request.SocialLoginRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.SocialRegisterRequest;
import com.bunyaminbanazili.berberrandevusistemi.response.SocialAuthResponse;
import com.bunyaminbanazili.berberrandevusistemi.social.AppleTokenRevoker;
import com.bunyaminbanazili.berberrandevusistemi.social.SocialIdentity;
import com.bunyaminbanazili.berberrandevusistemi.social.SocialProvider;
import com.bunyaminbanazili.berberrandevusistemi.social.SocialTokenVerifier;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Base64;
import java.util.Optional;

@Service
public class AuthService {

    private final AuthenticationManager authenticationManager;
    private final JwtTokenProvider jwtTokenProvider;
    private final PanelAccess access;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;
    private final OnboardingService onboardingService;
    private final AppProperties props;
    private final AccountCodeService codes;
    private final StaffRepository staffRepository;
    private final CustomUserDetailsService userDetailsService;
    private final SaloonServiceRepository saloonServiceRepository;
    private final LoginAttemptGuard loginAttemptGuard;
    private final SocialTokenVerifier socialVerifier;
    private final AppleTokenRevoker appleRevoker;
    private final AdminTotpService adminTotp;
    private final com.bunyaminbanazili.berberrandevusistemi.security.RefreshTokenGuard refreshGuard;
    private final CardSubscriptionRepository cards;
    private static final SecureRandom RANDOM = new SecureRandom();

    public AuthService(AuthenticationManager authenticationManager, JwtTokenProvider jwtTokenProvider,
                       PanelAccess access, PasswordEncoder passwordEncoder, Clock clock,
                       OnboardingService onboardingService, AppProperties props,
                       AccountCodeService codes, StaffRepository staffRepository,
                       CustomUserDetailsService userDetailsService,
                       SaloonServiceRepository saloonServiceRepository,
                       LoginAttemptGuard loginAttemptGuard,
                       SocialTokenVerifier socialVerifier,
                       AppleTokenRevoker appleRevoker,
                       AdminTotpService adminTotp,
                       com.bunyaminbanazili.berberrandevusistemi.security.RefreshTokenGuard refreshGuard,
                       CardSubscriptionRepository cards) {
        this.adminTotp = adminTotp;
        this.refreshGuard = refreshGuard;
        this.cards = cards;
        this.socialVerifier = socialVerifier;
        this.appleRevoker = appleRevoker;
        this.codes = codes;
        this.staffRepository = staffRepository;
        this.userDetailsService = userDetailsService;
        this.onboardingService = onboardingService;
        this.props = props;
        this.authenticationManager = authenticationManager;
        this.jwtTokenProvider = jwtTokenProvider;
        this.access = access;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
        this.saloonServiceRepository = saloonServiceRepository;
        this.loginAttemptGuard = loginAttemptGuard;
    }

    /** Sunucu içinden giriş (kayıt ve davetle katılım sonrası): istemci adresi yok. */
    @Transactional
    public AuthResponse login(LoginRequest r) {
        return login(r, null);
    }

    /**
     * Giriş. Hatalı deneme sayacı e-posta + istemci adresine göre tutulur (M5): başka adresten
     * deneyen biri gerçek sahibi dışarıda bırakamaz. Dağıtık denemeye karşı e-posta başına üst sınır ayrıca var.
     */
    @Transactional
    public AuthResponse login(LoginRequest r, String clientIp) {
        String email = r.email().trim();
        loginAttemptGuard.checkAllowed(email, clientIp);

        try {
            Authentication auth = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(email, r.password()));
            CustomUserDetails user = (CustomUserDetails) auth.getPrincipal();
            // Yönetici: ADMIN_TOTP_SECRET verildiyse şifreye ek olarak doğrulama uygulamasındaki 6 haneli kod
            if (user.isAdmin() && !adminTotp.verify(r.totpCode())) {
                loginAttemptGuard.recordFailure(email, clientIp);
                throw new TotpRequiredException(r.totpCode() == null || r.totpCode().isBlank()
                        ? "Doğrulama uygulamasındaki 6 haneli kodu girin" : "Doğrulama kodu hatalı");
            }
            loginAttemptGuard.recordSuccess(email, clientIp);
            String token = jwtTokenProvider.generateToken(user);

            if (user.isAdmin()) {
                return new AuthResponse(token, jwtTokenProvider.generateRefreshToken(user), "Bearer",
                        jwtTokenProvider.getExpirationMs(), jwtTokenProvider.getRefreshExpirationMs(), user.getRole(),
                        null, null, "Platform Yöneticisi", null, null, null, true, false, true, null, null, false, false);
            }
            Staff staff = access.currentStaff(user);
            staff.setLastSeenAt(LocalDateTime.now(clock));
            Business b = staff.getBusiness();
            return new AuthResponse(token, jwtTokenProvider.generateRefreshToken(user), "Bearer",
                    jwtTokenProvider.getExpirationMs(), jwtTokenProvider.getRefreshExpirationMs(), user.getRole(),
                    staff.getId(), b.getId(), staff.getFullName(), b.getName(), b.getSlug(),
                    b.getSubscriptionEndsAt(), b.isOpenForBooking(LocalDate.now(clock)), b.isTrial(),
                    staff.isEmailVerified(), b.isPublished(), computeSetupCompleted(b), b.getProfileHintDismissedAt() != null, autoRenew(b));
        } catch (BadCredentialsException e) {
            loginAttemptGuard.recordFailure(email, clientIp);
            throw e;
        }
    }

    /**
     * Süresi dolmuş erişim jetonunu yeniler.
     *
     * <p>Yenileme jetonu yalnız burada kabul edilir ({@code typ=refresh}); korumalı uçlarda
     * erişim jetonu yerine kullanılamaz. Kullanıcı bu arada pasife alınmış, silinmiş veya
     * şifresi değişmişse yenileme reddedilir — aksi halde iptal edilmiş bir oturum 90 gün
     * boyunca canlı kalırdı.</p>
     */
    @Transactional
    public AuthResponse refresh(String refreshToken) {
        JwtTokenProvider.TokenInfo info = jwtTokenProvider.validateRefreshAndGetInfo(refreshToken)
                .orElseThrow(() -> new BadRequestException("Yenileme jetonu geçersiz veya süresi dolmuş; tekrar giriş yapın"));
        // Döndürme (G-03): jti'siz eski jetonlar kabul edilmez, her jeton bir kez kullanılır
        JwtTokenProvider.RefreshClaims rc = jwtTokenProvider.refreshClaims(refreshToken)
                .orElseThrow(() -> new BadRequestException("Yenileme jetonu geçersiz veya süresi dolmuş; tekrar giriş yapın"));

        CustomUserDetails user;
        try {
            user = (CustomUserDetails) userDetailsService.loadUserByUsername(info.username());
        } catch (UsernameNotFoundException e) {
            throw new BadRequestException("Yenileme jetonu geçersiz veya süresi dolmuş; tekrar giriş yapın");
        }
        if (!user.isEnabled()) {
            throw new BadRequestException("Hesap artık etkin değil; tekrar giriş yapın");
        }
        // Şifre sıfırlama sonrası eski yenileme jetonları da geçersizdir (filtreyle aynı kural).
        if (JwtTokenProvider.iptalEdilmis(info.issuedAt(), user.getTokensValidAfter())
                || JwtTokenProvider.baskaHesabin(info, user)) {
            throw new BadRequestException("Oturumunuz sonlandırılmış; tekrar giriş yapın");
        }
        // Aynı jeton ikinci kez gelirse 60 sn tolerans içinde GRACE, sonra REUSED: bu cihazın zinciri (aile) tümden iptal edilir
        com.bunyaminbanazili.berberrandevusistemi.security.RefreshTokenGuard.Result consumeResult = refreshGuard.consume(rc.jti(), rc.family(), rc.expiresAt());
        if (consumeResult != com.bunyaminbanazili.berberrandevusistemi.security.RefreshTokenGuard.Result.OK
                && consumeResult != com.bunyaminbanazili.berberrandevusistemi.security.RefreshTokenGuard.Result.GRACE) {
            throw new BadRequestException("Oturumunuz sonlandırılmış; tekrar giriş yapın");
        }

        String token = jwtTokenProvider.generateToken(user);
        if (user.isAdmin()) {
            return new AuthResponse(token, jwtTokenProvider.generateRefreshToken(user, rc.family()), "Bearer",
                    jwtTokenProvider.getExpirationMs(), jwtTokenProvider.getRefreshExpirationMs(), user.getRole(),
                    null, null, "Platform Yöneticisi", null, null, null, true, false, true, null, null, false, false);
        }
        Staff staff = access.currentStaff(user);
        // Uygulama açıldıkça oturum yenilenir: "son görülme" buradan güncel kalır
        staff.setLastSeenAt(LocalDateTime.now(clock));
        Business b = staff.getBusiness();
        return new AuthResponse(token, jwtTokenProvider.generateRefreshToken(user, rc.family()), "Bearer",
                jwtTokenProvider.getExpirationMs(), jwtTokenProvider.getRefreshExpirationMs(), user.getRole(),
                staff.getId(), b.getId(), staff.getFullName(), b.getName(), b.getSlug(),
                b.getSubscriptionEndsAt(), b.isOpenForBooking(LocalDate.now(clock)), b.isTrial(),
                staff.isEmailVerified(), b.isPublished(), computeSetupCompleted(b), b.getProfileHintDismissedAt() != null, autoRenew(b));
    }

    /** Çıkış: yenileme jetonunun zinciri iptal edilir. Jeton bozuk/eskiyse sessizce geçilir (çıkış her zaman başarılı). */
    public void logout(String refreshToken) {
        jwtTokenProvider.refreshClaims(refreshToken)
                .ifPresent(rc -> refreshGuard.revoke(rc.jti(), rc.family(), rc.expiresAt()));
    }

    /** Mobil uygulamadan "İşletme hesabıyla kaydol": işletme + sahip hesabı açılır, deneme süresi başlar, giriş yapılmış döner. */
    @Transactional
    public AuthResponse registerBusiness(RegisterBusinessRequest r) {
        Business b = onboardingService.createBusiness(r.businessName(), null, r.fullName(), r.email(), r.password(),
                r.phoneNumber(), LocalDate.now(clock).plusDays(props.trialDays()), true);
        b.setCategory(r.category());
        b.setAudience(r.audience());
        b.getStaff().stream().filter(Staff::isOwner).findFirst().ifPresent(owner -> {
            if (props.emailVerificationRequired()) {
                // Doğrulama kodu e-postayla gider; doğrulanana kadar işletme sayfası müşteriye kapalı
                codes.issueAndSend(owner, CodePurpose.EMAIL_VERIFY);
            } else {
                markVerified(owner);
            }
        });
        return login(new LoginRequest(r.email().trim().toLowerCase(java.util.Locale.ROOT), r.password()));
    }

    /**
     * Şifre değiştirme (M4): diğer cihazlardaki oturumlar kapanır, bu cihaz yeni jetonlarla devam eder.
     *
     * <p>Değişiklik anı GERÇEK saatle yazılır (jetonlar da gerçek saatle imzalanır; bkz. resetPassword).
     * Yeni jetonlar bundan sonra üretildiği için {@code iat >= tokensValidAfter} olur ve geçerli kalır;
     * eski cihazlardaki daha önce verilmiş jetonlar düşer.</p>
     *
     * @return giriş yanıtıyla aynı biçim (yeni erişim + yenileme jetonu)
     */
    @Transactional
    public AuthResponse changePassword(CustomUserDetails user, ChangePasswordRequest r) {
        if (user.isAdmin()) {
            throw new BadRequestException("Yönetici şifresi sunucu ayarlarından (ADMIN_PASSWORD) değiştirilir");
        }
        Staff staff = access.currentStaff(user);
        if (!passwordEncoder.matches(r.oldPassword(), staff.getPassword())) {
            throw new BadRequestException("Mevcut şifre yanlış");
        }
        staff.setPassword(passwordEncoder.encode(r.newPassword()));
        staff.setCredentialsChangedAt(LocalDateTime.now(ZoneId.of(props.timezone())));

        Business b = staff.getBusiness();
        return new AuthResponse(jwtTokenProvider.generateToken(user), jwtTokenProvider.generateRefreshToken(user), "Bearer",
                jwtTokenProvider.getExpirationMs(), jwtTokenProvider.getRefreshExpirationMs(), user.getRole(),
                staff.getId(), b.getId(), staff.getFullName(), b.getName(), b.getSlug(),
                b.getSubscriptionEndsAt(), b.isOpenForBooking(LocalDate.now(clock)), b.isTrial(),
                staff.isEmailVerified(), b.isPublished(), computeSetupCompleted(b), b.getProfileHintDismissedAt() != null, autoRenew(b));
    }

    // ------------------------------------------------------------------ Google / Apple ile giriş

    /**
     * Google / Apple kimlik jetonuyla giriş. Hesap önce sağlayıcı kimliğiyle ({@code sub}), yoksa
     * e-postayla aranır; e-postayla bulunan hesap bu sağlayıcıya bağlanır (sağlayıcı e-postayı doğruladı).
     * Hesap yoksa kayıt gerektiği bildirilir; hesap AÇILMAZ (işletme adı ve telefon gerekir).
     */
    @Transactional
    public SocialAuthResponse socialLogin(SocialLoginRequest r) {
        SocialIdentity id = socialVerifier.verify(r.provider(), r.idToken());
        Staff staff = findBySubject(id).orElse(null);
        if (staff == null) {
            staff = staffRepository.findByEmailIgnoreCase(id.email()).orElse(null);
            if (staff == null) {
                return new SocialAuthResponse(true, null, id.email(), id.name());
            }
            // Bu e-posta aynı sağlayıcının BAŞKA bir hesabına bağlıysa sessizce devralma
            if (subjectOf(staff, id.provider()) != null) {
                throw new BadRequestException("Bu e-posta başka bir " + label(id.provider()) + " hesabına bağlı; e-posta ve şifreyle giriş yapın");
            }
            setSubject(staff, id);
            if (!staff.isEmailVerified()) {
                // Doğrulanmamış hesabı e-postanın sahibi değil başkası açmış olabilir (hesabı önceden ele geçirme):
                // o kişinin şifresi ve önceden verilmiş jetonları geçersiz olur. Gerçek sahip şifreyi
                // "Şifremi unuttum" ile yeniden belirleyebilir.
                staff.setPassword(passwordEncoder.encode(randomPassword()));
                staff.setCredentialsChangedAt(LocalDateTime.now(ZoneId.of(props.timezone())));
            }
        }
        // Sağlayıcı bu adresi doğruladı: hesap e-postasıyla aynıysa hesap da doğrulanmış sayılır
        if (staff.getEmail().equalsIgnoreCase(id.email())) markVerified(staff);
        storeAppleRefreshToken(staff, id.provider(), r.authorizationCode());
        return new SocialAuthResponse(false, fullSession(staff), null, null);
    }

    /**
     * Google / Apple ile "İşletme hesabıyla kaydol": işletme + sahip hesabı açılır. E-posta sağlayıcıdan gelir
     * ve doğrulanmış sayılır. Şifre rastgeledir, kimseye gösterilmez; istenirse "Şifremi unuttum" ile belirlenir.
     */
    @Transactional
    public AuthResponse socialRegister(SocialRegisterRequest r) {
        SocialIdentity id = socialVerifier.verify(r.provider(), r.idToken());
        if (findBySubject(id).isPresent()) {
            throw new ResourceAlreadyExistsException("Bu " + label(id.provider()) + " hesabıyla zaten kayıtlısınız; giriş yapın");
        }
        // E-posta başka hesapta kullanılıyorsa (veya yönetici adresiyse) newStaff reddeder
        Business b = onboardingService.createBusiness(r.businessName(), null, r.fullName(), id.email(), randomPassword(),
                r.phoneNumber(), LocalDate.now(clock).plusDays(props.trialDays()), true);
        b.setCategory(r.category());
        b.setAudience(r.audience());
        Staff owner = b.getStaff().stream().filter(Staff::isOwner).findFirst().orElseThrow();
        setSubject(owner, id);
        markVerified(owner);
        storeAppleRefreshToken(owner, id.provider(), r.authorizationCode());
        return fullSession(owner);
    }

    private void storeAppleRefreshToken(Staff staff, SocialProvider provider, String authorizationCode) {
        if (provider == SocialProvider.APPLE && authorizationCode != null && !authorizationCode.isBlank()) {
            appleRevoker.exchangeAuthorizationCode(authorizationCode).ifPresent(staff::setAppleRefreshToken);
        }
    }

    private Optional<Staff> findBySubject(SocialIdentity id) {
        return id.provider() == SocialProvider.GOOGLE
                ? staffRepository.findByGoogleSubject(id.subject())
                : staffRepository.findByAppleSubject(id.subject());
    }

    private static String subjectOf(Staff s, SocialProvider p) {
        return p == SocialProvider.GOOGLE ? s.getGoogleSubject() : s.getAppleSubject();
    }

    private static void setSubject(Staff s, SocialIdentity id) {
        if (id.provider() == SocialProvider.GOOGLE) s.setGoogleSubject(id.subject());
        else s.setAppleSubject(id.subject());
    }

    private static String label(SocialProvider p) {
        return p == SocialProvider.GOOGLE ? "Google" : "Apple";
    }

    private static String randomPassword() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** Şifresiz giriş sonrası yeni erişim + yenileme jetonu (giriş yanıtıyla aynı biçim). */
    private AuthResponse fullSession(Staff staff) {
        CustomUserDetails user = (CustomUserDetails) userDetailsService.loadUserByUsername(staff.getEmail());
        if (user.isAdmin() || !user.isEnabled()) {
            throw new BadRequestException("Hesabınız etkin değil; işletme sahibiyle görüşün");
        }
        staff.setLastSeenAt(LocalDateTime.now(clock));
        Business b = staff.getBusiness();
        return new AuthResponse(jwtTokenProvider.generateToken(user), jwtTokenProvider.generateRefreshToken(user), "Bearer",
                jwtTokenProvider.getExpirationMs(), jwtTokenProvider.getRefreshExpirationMs(), user.getRole(),
                staff.getId(), b.getId(), staff.getFullName(), b.getName(), b.getSlug(),
                b.getSubscriptionEndsAt(), b.isOpenForBooking(LocalDate.now(clock)), b.isTrial(),
                staff.isEmailVerified(), b.isPublished(), computeSetupCompleted(b), b.getProfileHintDismissedAt() != null, autoRenew(b));
    }

    // ------------------------------------------------------------------ e-posta doğrulama

    /** Kayıtta gelen 6 haneli kodla e-postayı doğrular; sahipse işletme sayfası yayına girer. */
    @Transactional(noRollbackFor = BadRequestException.class)
    public AuthResponse verifyEmail(CustomUserDetails user, String code, String accessToken) {
        Staff staff = requireStaff(user);
        if (!staff.isEmailVerified()) {
            codes.consume(staff, CodePurpose.EMAIL_VERIFY, code);
            staff.setEmailVerifiedAt(LocalDateTime.now(clock));
            if (staff.isOwner()) staff.getBusiness().setPublished(true);
        }
        return sessionFor(staff, accessToken);
    }

    @Transactional
    public void resendVerification(CustomUserDetails user) {
        Staff staff = requireStaff(user);
        if (staff.isEmailVerified()) throw new BadRequestException("E-posta adresiniz zaten doğrulanmış");
        if (!codes.canIssue(staff, CodePurpose.EMAIL_VERIFY)) {
            throw new TooManyRequestsException("Yeni kod için bir dakika bekleyin");
        }
        codes.issueAndSend(staff, CodePurpose.EMAIL_VERIFY);
    }

    // ------------------------------------------------------------------ şifremi unuttum

    /**
     * Kayıtlı ve aktif bir hesapsa sıfırlama kodu gönderir. Cevap her durumda aynıdır:
     * dışarıdan hangi e-postaların kayıtlı olduğu anlaşılamaz.
     */
    @Transactional
    public void forgotPassword(String email) {
        staffRepository.findByEmailIgnoreCase(email.trim())
                .filter(s -> s.isActive() && s.getBusiness().isActive())
                .filter(s -> codes.canIssue(s, CodePurpose.PASSWORD_RESET))
                .ifPresent(s -> codes.issueAndSend(s, CodePurpose.PASSWORD_RESET));
    }

    /** Sıfırlama kodu doğru mu (kodu harcamaz). Yanlış deneme 5 hak sayacına yazılır. */
    @Transactional(noRollbackFor = BadRequestException.class)
    public void verifyResetCode(VerifyResetCodeRequest r) {
        Staff staff = staffRepository.findByEmailIgnoreCase(r.email().trim())
                .orElseThrow(() -> new BadRequestException("Kod hatalı veya süresi dolmuş. Yeni kod isteyebilirsiniz."));
        codes.check(staff, CodePurpose.PASSWORD_RESET, r.code());
    }

    /** Kodla yeni şifre belirler; diğer cihazlardaki oturumlar kapanır. */
    @Transactional(noRollbackFor = BadRequestException.class)
    public void resetPassword(ResetPasswordRequest r) {
        Staff staff = staffRepository.findByEmailIgnoreCase(r.email().trim())
                .orElseThrow(() -> new BadRequestException("Kod hatalı veya süresi dolmuş. Yeni kod isteyebilirsiniz."));
        codes.consume(staff, CodePurpose.PASSWORD_RESET, r.code());
        staff.setPassword(passwordEncoder.encode(r.newPassword()));
        // Şifresini e-postayla sıfırlayan gerçek sahip: hatalı deneme kilitleri kalkar
        loginAttemptGuard.reset(staff.getEmail());
        // Oturum iptali gerçek saatle yapılır (token'lar da gerçek saatle imzalanır)
        staff.setCredentialsChangedAt(LocalDateTime.now(ZoneId.of(props.timezone())));
        // Kodu e-postadan aldığı için adres de doğrulanmış olur
        if (!staff.isEmailVerified()) {
            staff.setEmailVerifiedAt(LocalDateTime.now(clock));
            if (staff.isOwner()) staff.getBusiness().setPublished(true);
        }
    }

    /** E-posta doğrulaması kapalıyken: hesap doğrulanmış sayılır, sahipse işletme sayfası yayına girer. */
    public void markVerified(Staff staff) {
        if (staff.isEmailVerified()) return;
        staff.setEmailVerifiedAt(LocalDateTime.now(clock));
        if (staff.isOwner()) staff.getBusiness().setPublished(true);
    }

    private Staff requireStaff(CustomUserDetails user) {
        if (user.isAdmin()) throw new BadRequestException("Bu işlem yönetici hesabı için geçerli değil");
        return access.currentStaff(user);
    }

    /** Mevcut token'la güncel oturum bilgisini döner (doğrulamadan sonra uygulama ekranı yenilesin). */
    private AuthResponse sessionFor(Staff staff, String accessToken) {
        Business b = staff.getBusiness();
        // Yenileme jetonu burada üretilmez: istemci elindeki jetonu korur (null = değişmedi).
        return new AuthResponse(accessToken, null, "Bearer",
                jwtTokenProvider.getExpirationMs(), jwtTokenProvider.getRefreshExpirationMs(),
                staff.isOwner() ? CustomUserDetails.OWNER : CustomUserDetails.STAFF,
                staff.getId(), b.getId(), staff.getFullName(), b.getName(), b.getSlug(),
                b.getSubscriptionEndsAt(), b.isOpenForBooking(LocalDate.now(clock)), b.isTrial(),
                staff.isEmailVerified(), b.isPublished(), computeSetupCompleted(b), b.getProfileHintDismissedAt() != null, autoRenew(b));
    }

    private boolean autoRenew(Business b) {
        return cards.findByBusinessIdOrderByIdDesc(b.getId()).stream().anyMatch(CardSubscription::willRenew);
    }

    /**
     * İşletme kurulumu tamamlandı mı: adres dolu VE en az bir aktif hizmet var.
     * Cihazdan bağımsız, hesaba ait bir bilgidir.
     */
    private Boolean computeSetupCompleted(Business b) {
        String address = b.getAddress();
        boolean hasAddress = address != null && !address.isBlank();
        if (!hasAddress) return false;
        return saloonServiceRepository.countByBusinessIdAndActiveTrue(b.getId()) > 0;
    }
}
