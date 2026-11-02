package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.account.AccountCodeService;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.enums.CodePurpose;
import com.bunyaminbanazili.berberrandevusistemi.exception.TooManyRequestsException;
import com.bunyaminbanazili.berberrandevusistemi.repository.StaffRepository;
import com.bunyaminbanazili.berberrandevusistemi.request.ResetPasswordRequest;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException;
import com.bunyaminbanazili.berberrandevusistemi.request.ChangePasswordRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.LoginRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.RegisterBusinessRequest;
import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.bunyaminbanazili.berberrandevusistemi.response.AuthResponse;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import com.bunyaminbanazili.berberrandevusistemi.security.JwtTokenProvider;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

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

    public AuthService(AuthenticationManager authenticationManager, JwtTokenProvider jwtTokenProvider,
                       PanelAccess access, PasswordEncoder passwordEncoder, Clock clock,
                       OnboardingService onboardingService, AppProperties props,
                       AccountCodeService codes, StaffRepository staffRepository) {
        this.codes = codes;
        this.staffRepository = staffRepository;
        this.onboardingService = onboardingService;
        this.props = props;
        this.authenticationManager = authenticationManager;
        this.jwtTokenProvider = jwtTokenProvider;
        this.access = access;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest r) {
        Authentication auth = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(r.email().trim(), r.password()));
        CustomUserDetails user = (CustomUserDetails) auth.getPrincipal();
        String token = jwtTokenProvider.generateToken(user);

        if (user.isAdmin()) {
            return new AuthResponse(token, "Bearer", jwtTokenProvider.getExpirationMs(), user.getRole(),
                    null, null, "Platform Yöneticisi", null, null, null, true, false, true, null);
        }
        Staff staff = access.currentStaff(user);
        Business b = staff.getBusiness();
        return new AuthResponse(token, "Bearer", jwtTokenProvider.getExpirationMs(), user.getRole(),
                staff.getId(), b.getId(), staff.getFullName(), b.getName(), b.getSlug(),
                b.getSubscriptionEndsAt(), b.isOpenForBooking(LocalDate.now(clock)), b.isTrial(),
                staff.isEmailVerified(), b.isPublished());
    }

    /** Mobil uygulamadan "İşletme hesabıyla kaydol": işletme + sahip hesabı açılır, deneme süresi başlar, giriş yapılmış döner. */
    @Transactional
    public AuthResponse registerBusiness(RegisterBusinessRequest r) {
        Business b = onboardingService.createBusiness(r.businessName(), null, r.fullName(), r.email(), r.password(),
                r.phoneNumber(), LocalDate.now(clock).plusDays(props.trialDays()), true);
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

    @Transactional
    public void changePassword(CustomUserDetails user, ChangePasswordRequest r) {
        if (user.isAdmin()) {
            throw new BadRequestException("Yönetici şifresi sunucu ayarlarından (ADMIN_PASSWORD) değiştirilir");
        }
        Staff staff = access.currentStaff(user);
        if (!passwordEncoder.matches(r.oldPassword(), staff.getPassword())) {
            throw new BadRequestException("Mevcut şifre yanlış");
        }
        staff.setPassword(passwordEncoder.encode(r.newPassword()));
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

    /** Kodla yeni şifre belirler; diğer cihazlardaki oturumlar kapanır. */
    @Transactional(noRollbackFor = BadRequestException.class)
    public void resetPassword(ResetPasswordRequest r) {
        Staff staff = staffRepository.findByEmailIgnoreCase(r.email().trim())
                .orElseThrow(() -> new BadRequestException("Kod hatalı veya süresi dolmuş. Yeni kod isteyebilirsiniz."));
        codes.consume(staff, CodePurpose.PASSWORD_RESET, r.code());
        staff.setPassword(passwordEncoder.encode(r.newPassword()));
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
        return new AuthResponse(accessToken, "Bearer", jwtTokenProvider.getExpirationMs(),
                staff.isOwner() ? CustomUserDetails.OWNER : CustomUserDetails.STAFF,
                staff.getId(), b.getId(), staff.getFullName(), b.getName(), b.getSlug(),
                b.getSubscriptionEndsAt(), b.isOpenForBooking(LocalDate.now(clock)), b.isTrial(),
                staff.isEmailVerified(), b.isPublished());
    }
}
