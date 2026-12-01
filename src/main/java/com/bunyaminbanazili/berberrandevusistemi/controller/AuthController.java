package com.bunyaminbanazili.berberrandevusistemi.controller;

import com.bunyaminbanazili.berberrandevusistemi.request.ChangePasswordRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.ForgotPasswordRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.JoinWithInviteRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.ResetPasswordRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.VerifyEmailRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.VerifyResetCodeRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.LoginRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.RefreshRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.RegisterBusinessRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.SocialLoginRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.SocialRegisterRequest;
import com.bunyaminbanazili.berberrandevusistemi.response.SocialAuthResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.AuthResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.InvitePreviewResponse;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import com.bunyaminbanazili.berberrandevusistemi.service.AuthService;
import com.bunyaminbanazili.berberrandevusistemi.service.InviteService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** Giriş ve işletme kaydı. Berber, işletme sahibi ve platform yöneticisi aynı giriş adresini kullanır. Müşteri giriş yapmaz. */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final InviteService inviteService;

    public AuthController(AuthService authService, InviteService inviteService) {
        this.authService = authService;
        this.inviteService = inviteService;
    }

    /** Davet kodunu kontrol eder: hangi işletmeye katılacağını gösterir (giriş gerekmez). */
    @GetMapping("/invites/{code}")
    public InvitePreviewResponse invite(@PathVariable String code) {
        return inviteService.preview(code);
    }

    /** Davet koduyla çalışan hesabı açar; başarılıysa giriş yapılmış token döner. */
    @PostMapping("/join")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthResponse join(@Valid @RequestBody JoinWithInviteRequest request) {
        return inviteService.join(request);
    }

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        // server.forward-headers-strategy=native: vekil (Caddy) arkasında da gerçek istemci adresi
        return authService.login(request, http.getRemoteAddr());
    }

    /**
     * Erişim jetonunu yeniler. Giriş gerekmez (jetonun kendisi kimlik kanıtıdır) ama
     * istek {@code typ=refresh} taşıyan bir jetonla yapılmalıdır.
     */
    @PostMapping("/refresh")
    public AuthResponse refresh(@Valid @RequestBody RefreshRequest request) {
        return authService.refresh(request.refreshToken());
    }

    /** Çıkış: bu cihazın yenileme jetonu zinciri sunucuda iptal edilir. Yanıt her zaman 204. */
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@Valid @RequestBody RefreshRequest request) {
        authService.logout(request.refreshToken());
    }

    /** Mobil uygulamada "İşletme hesabıyla kaydol". Başarılıysa direkt giriş yapılmış token döner. */
    @PostMapping("/register-business")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthResponse registerBusiness(@Valid @RequestBody RegisterBusinessRequest request) {
        return authService.registerBusiness(request);
    }

    /** Google / Apple ile giriş. Hesap yoksa {@code registrationRequired=true} döner (hesap açılmaz). */
    @PostMapping("/social")
    public SocialAuthResponse social(@Valid @RequestBody SocialLoginRequest request) {
        return authService.socialLogin(request);
    }

    /** Google / Apple ile "İşletme hesabıyla kaydol": e-posta sağlayıcıdan gelir, şifre sorulmaz. */
    @PostMapping("/social/register")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthResponse socialRegister(@Valid @RequestBody SocialRegisterRequest request) {
        return authService.socialRegister(request);
    }

    /** Şifremi unuttum: kayıtlıysa e-postaya 6 haneli kod gider. Cevap her zaman 204'tür. */
    @PostMapping("/forgot-password")
    public ResponseEntity<Void> forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
        authService.forgotPassword(request.email());
        return ResponseEntity.noContent().build();
    }

    /** Kod doğru mu? Doğruysa 204 (kod harcanmaz; yeni şifre adımında reset-password ile kullanılır). */
    @PostMapping("/verify-reset-code")
    public ResponseEntity<Void> verifyResetCode(@Valid @RequestBody VerifyResetCodeRequest request) {
        authService.verifyResetCode(request);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/reset-password")
    public ResponseEntity<Void> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        authService.resetPassword(request);
        return ResponseEntity.noContent().build();
    }

    /** Kayıttan sonra e-postaya gelen kodla doğrulama. Güncel oturum bilgisini döner. */
    @PostMapping("/verify-email")
    public AuthResponse verifyEmail(@AuthenticationPrincipal CustomUserDetails user,
                                    @Valid @RequestBody VerifyEmailRequest request,
                                    @RequestHeader("Authorization") String authorization) {
        return authService.verifyEmail(user, request.code(), authorization.substring("Bearer ".length()));
    }

    @PostMapping("/resend-verification")
    public ResponseEntity<Void> resendVerification(@AuthenticationPrincipal CustomUserDetails user) {
        authService.resendVerification(user);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/change-password")
    public AuthResponse changePassword(@AuthenticationPrincipal CustomUserDetails user,
                                       @Valid @RequestBody ChangePasswordRequest request) {
        // 200 + giriş yanıtı: diğer cihazların oturumu kapanır, bu cihaz dönen jetonlarla devam eder (M4)
        return authService.changePassword(user, request);
    }
}
