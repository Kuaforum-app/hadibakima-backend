package com.bunyaminbanazili.berberrandevusistemi.security;

import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.repository.StaffRepository;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomUserDetailsService implements UserDetailsService {

    private final StaffRepository staffRepository;
    private final AppProperties props;
    private final String adminPasswordHash;
    private final java.time.Instant adminTokensValidAfter;

    public CustomUserDetailsService(StaffRepository staffRepository, AppProperties props, PasswordEncoder encoder) {
        this.staffRepository = staffRepository;
        this.props = props;
        // Yönetici hesabı ortam değişkenleriyle tanımlanır; tanımlı değilse yönetici girişi kapalıdır
        this.adminPasswordHash = props.adminEnabled() ? encoder.encode(props.admin().password()) : null;
        // Yönetici şifresi ortam değişkeninden gelir; sunucu yeniden başlayınca (şifre değişimi dahil) eski yönetici oturumları düşer
        this.adminTokensValidAfter = java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        if (email == null) throw new UsernameNotFoundException("Kullanıcı bulunamadı");

        if (adminPasswordHash != null && props.admin().isAdminEmail(email)) {
            return new CustomUserDetails(null, null, email.trim().toLowerCase(java.util.Locale.ROOT), adminPasswordHash,
                    CustomUserDetails.ADMIN, true, adminTokensValidAfter);
        }

        Staff staff = staffRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new UsernameNotFoundException("Kullanıcı bulunamadı"));
        String role = staff.isOwner() ? CustomUserDetails.OWNER : CustomUserDetails.STAFF;
        // İşletme platform tarafından durdurulduysa çalışanlar da giriş yapamaz
        boolean enabled = staff.isActive() && staff.getBusiness().isActive();
        java.time.Instant validAfter = staff.getCredentialsChangedAt() == null ? null
                : staff.getCredentialsChangedAt().atZone(java.time.ZoneId.of(props.timezone())).toInstant();
        return new CustomUserDetails(staff.getId(), staff.getBusiness().getId(), staff.getEmail(),
                staff.getPassword(), role, enabled, validAfter);
    }
}
