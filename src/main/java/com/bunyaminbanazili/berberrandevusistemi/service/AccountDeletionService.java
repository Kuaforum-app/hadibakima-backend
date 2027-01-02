package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.billing.CardSubscriptionService;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException;
import com.bunyaminbanazili.berberrandevusistemi.request.DeleteAccountRequest;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import com.bunyaminbanazili.berberrandevusistemi.social.AppleTokenRevoker;
import com.bunyaminbanazili.berberrandevusistemi.social.SocialIdentity;
import com.bunyaminbanazili.berberrandevusistemi.social.SocialProvider;
import com.bunyaminbanazili.berberrandevusistemi.social.SocialTokenVerifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Hesap silme (Google Play / App Store ve KVKK gereği uygulama içinden yapılabilmeli).
 * <ul>
 *   <li><b>Çalışan</b>: hesabı kapanır, kişisel bilgileri (ad, e-posta, telefon, fotoğraflar, biyografi) silinir.
 *       Geçmiş randevular işletmenin kaydı olduğu için kalır, berber adı "Eski personel" görünür.</li>
 *   <li><b>İşletme sahibi</b>: işletme bütünüyle silinir: çalışanlar, hizmetler, randevular ve müşteri
 *       bilgileri, davetler, fotoğraf ve videolar. Geri alınamaz.</li>
 * </ul>
 * Güvenlik için mevcut şifre istenir.
 */
@Service
public class AccountDeletionService {

    private static final Logger log = LoggerFactory.getLogger(AccountDeletionService.class);

    private final PanelAccess access;
    private final PasswordEncoder passwordEncoder;
    private final JdbcTemplate jdbc;
    private final FileStorageService files;
    private final StaffDepartureService departure;
    private final MediaCleanupService mediaCleanup;
    private final SocialTokenVerifier socialVerifier;
    private final AppleTokenRevoker appleRevoker;
    private final CardSubscriptionService cardSubscriptions;

    public AccountDeletionService(PanelAccess access, PasswordEncoder passwordEncoder, JdbcTemplate jdbc,
                                  FileStorageService files, StaffDepartureService departure,
                                  SocialTokenVerifier socialVerifier, AppleTokenRevoker appleRevoker,
                                  MediaCleanupService mediaCleanup, CardSubscriptionService cardSubscriptions) {
        this.mediaCleanup = mediaCleanup;
        this.departure = departure;
        this.access = access;
        this.passwordEncoder = passwordEncoder;
        this.jdbc = jdbc;
        this.files = files;
        this.socialVerifier = socialVerifier;
        this.appleRevoker = appleRevoker;
        this.cardSubscriptions = cardSubscriptions;
    }

    @Transactional
    public void deleteMyAccount(CustomUserDetails user, DeleteAccountRequest r) {
        if (user.isAdmin()) throw new BadRequestException("Yönetici hesabı uygulamadan silinemez");
        Staff staff = access.currentStaff(user);
        confirm(staff, r);
        String appleAuthCode = r.provider() == SocialProvider.APPLE ? r.authorizationCode() : null;
        if (staff.isOwner()) {
            String ownerRefresh = staff.getAppleRefreshToken();
            List<String> otherAppleRefreshTokens = staff.getBusiness().getStaff().stream()
                    .filter(s -> !s.getId().equals(staff.getId()))
                    .map(Staff::getAppleRefreshToken)
                    .filter(t -> t != null && !t.isBlank())
                    .toList();
            deleteBusinessData(staff.getBusiness());
            afterCommit(() -> {
                if ((appleAuthCode != null && !appleAuthCode.isBlank()) || (ownerRefresh != null && !ownerRefresh.isBlank())) {
                    appleRevoker.revoke(appleAuthCode, ownerRefresh);
                }
                for (String token : otherAppleRefreshTokens) {
                    appleRevoker.revoke(null, token);
                }
            });
        } else {
            // Önce ileri randevular: onaylı randevusu olan çalışan hesabını silemez (sahip taşımalı/iptal etmeli)
            departure.release(staff);
            String staffRefresh = staff.getAppleRefreshToken();
            anonymizeStaff(staff);
            if ((appleAuthCode != null && !appleAuthCode.isBlank()) || (staffRefresh != null && !staffRefresh.isBlank())) {
                afterCommit(() -> appleRevoker.revoke(appleAuthCode, staffRefresh));
            }
        }
    }

    private void confirm(Staff staff, DeleteAccountRequest r) {
        if (r.idToken() != null && !r.idToken().isBlank()) {
            if (r.provider() == null) {
                throw new BadRequestException("Sağlayıcı seçilmedi");
            }
            SocialIdentity id = socialVerifier.verify(r.provider(), r.idToken());
            String sub = r.provider() == SocialProvider.GOOGLE ? staff.getGoogleSubject() : staff.getAppleSubject();
            if (sub == null || !sub.equals(id.subject())) {
                throw new BadRequestException("Bu hesap o Google/Apple hesabına bağlı değil");
            }
            return;
        }
        // Şifre ile onay
        if (r.password() == null || !passwordEncoder.matches(r.password(), staff.getPassword())) {
            throw new BadRequestException("Şifre yanlış");
        }
    }

    private void anonymizeStaff(Staff s) {
        List<String> media = new ArrayList<>(s.getPortfolioImages());
        if (s.getAvatarUrl() != null) media.add(s.getAvatarUrl());
        Long id = s.getId();

        s.setFullName("Eski personel");
        s.setEmail("silindi-" + id + "-" + UUID.randomUUID().toString().substring(0, 8) + "@hadibakima.invalid");
        s.setPassword(passwordEncoder.encode(UUID.randomUUID().toString()));
        s.setPhoneNumber(null);
        s.setTitle(null);
        s.setBio(null);
        s.setAvatarUrl(null);
        s.setExperienceYears(null);
        s.setGoogleSubject(null);
        s.setAppleSubject(null);
        s.setAppleRefreshToken(null);
        s.getCertificates().clear();
        s.getPortfolioImages().clear();
        s.getServices().clear();
        s.setActive(false);

        jdbc.update("DELETE FROM device_tokens WHERE staff_id = ?", id);
        jdbc.update("DELETE FROM account_codes WHERE staff_id = ?", id);
        // İleri tarihli engellemeleri (izin, mola) kaldır
        jdbc.update("DELETE FROM time_blocks WHERE staff_id = ?", id);
        jdbc.update("UPDATE session_package_usages SET staff_name = 'Eski personel' WHERE staff_id = ?", id);
        jdbc.update("UPDATE cash_entries SET staff_name = 'Eski personel' WHERE staff_id = ?", id);
        jdbc.update("UPDATE appointment_reviews SET staff_name = 'Eski personel' WHERE staff_id = ?", id);
        jdbc.update("UPDATE announcements SET created_by_name = 'Eski personel' WHERE created_by_staff_id = ?", id);
        // Yalnız işletmede (vitrin + diğer personel) hiçbir yerde kullanılmayan dosyalar silinir
        mediaCleanup.deleteIfUnused(s.getBusiness(), media);
        log.info("Çalışan hesabı silindi (id={}, işletme={})", id, s.getBusiness().getId());
    }

    @Transactional
    public void deleteBusinessData(Business b) {
        Long id = b.getId();
        // İptal iyzico'da işlem bitince yapılır, satır işletme silinse de kalır.
        cardSubscriptions.requestCancelFor(id);
        String staffOf = "SELECT id FROM staff WHERE business_id = ?";
        jdbc.update("DELETE FROM announcement_recipients WHERE business_id = ?", id);
        jdbc.update("DELETE FROM announcements WHERE business_id = ?", id);
        jdbc.update("DELETE FROM appointment_reviews WHERE business_id = ?", id);
        jdbc.update("DELETE FROM cash_entries WHERE business_id = ?", id);
        jdbc.update("DELETE FROM session_package_usages WHERE business_id = ?", id);
        jdbc.update("DELETE FROM session_packages WHERE business_id = ?", id);
        jdbc.update("DELETE FROM appointment_services WHERE appointment_id IN (SELECT id FROM appointments WHERE business_id = ?)", id);
        jdbc.update("DELETE FROM appointments WHERE business_id = ?", id);
        jdbc.update("DELETE FROM time_blocks WHERE staff_id IN (" + staffOf + ")", id);
        jdbc.update("DELETE FROM device_tokens WHERE staff_id IN (" + staffOf + ")", id);
        jdbc.update("DELETE FROM account_codes WHERE staff_id IN (" + staffOf + ")", id);
        jdbc.update("DELETE FROM staff_certificates WHERE staff_id IN (" + staffOf + ")", id);
        jdbc.update("DELETE FROM staff_portfolio WHERE staff_id IN (" + staffOf + ")", id);
        jdbc.update("DELETE FROM staff_off_days WHERE staff_id IN (" + staffOf + ")", id);
        jdbc.update("DELETE FROM staff_services WHERE staff_id IN (" + staffOf + ")", id);
        jdbc.update("DELETE FROM staff_invites WHERE business_id = ?", id);
        jdbc.update("DELETE FROM staff WHERE business_id = ?", id);
        // Etiketler hizmete bileşik FK ile bağlı: hizmetlerden ÖNCE silinmeli
        jdbc.update("DELETE FROM media_tags WHERE business_id = ?", id);
        jdbc.update("DELETE FROM saloon_services WHERE business_id = ?", id);
        jdbc.update("DELETE FROM business_gallery WHERE business_id = ?", id);
        jdbc.update("DELETE FROM business_videos WHERE business_id = ?", id);
        jdbc.update("DELETE FROM business_closed_days WHERE business_id = ?", id);
        jdbc.update("DELETE FROM customers WHERE business_id = ?", id);
        jdbc.update("DELETE FROM businesses WHERE id = ?", id);
        afterCommit(() -> files.deleteBusinessFiles(id));
        log.info("İşletme hesabı silindi (id={})", id);
    }

    /** Dosyalar ancak veritabanı silmesi kesinleşince silinir. */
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
}
