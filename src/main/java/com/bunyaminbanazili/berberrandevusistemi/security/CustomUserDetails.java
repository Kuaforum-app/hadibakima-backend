package com.bunyaminbanazili.berberrandevusistemi.security;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;

/**
 * Giriş yapan kullanıcı. Üç tip vardır:
 * ADMIN (platform yöneticisi, staffId/businessId yok), OWNER (işletme sahibi), STAFF (çalışan).
 * OWNER aynı zamanda bir berber olduğu için ROLE_STAFF yetkisine de sahiptir.
 */
public class CustomUserDetails implements UserDetails {

    public static final String ADMIN = "ADMIN";
    public static final String OWNER = "OWNER";
    public static final String STAFF = "STAFF";

    private final Long staffId;
    private final Long businessId;
    private final String email;
    private final String password;
    private final String role;
    private final boolean enabled;
    /** Bu andan önce verilmiş token'lar kabul edilmez (şifre sıfırlama sonrası). Boşsa sınır yok. */
    private final java.time.Instant tokensValidAfter;

    public CustomUserDetails(Long staffId, Long businessId, String email, String password, String role, boolean enabled) {
        this(staffId, businessId, email, password, role, enabled, null);
    }

    public CustomUserDetails(Long staffId, Long businessId, String email, String password, String role, boolean enabled,
                             java.time.Instant tokensValidAfter) {
        this.tokensValidAfter = tokensValidAfter;
        this.staffId = staffId;
        this.businessId = businessId;
        this.email = email;
        this.password = password;
        this.role = role;
        this.enabled = enabled;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return switch (role) {
            case ADMIN -> List.of(new SimpleGrantedAuthority("ROLE_ADMIN"));
            case OWNER -> List.of(new SimpleGrantedAuthority("ROLE_OWNER"), new SimpleGrantedAuthority("ROLE_STAFF"));
            default -> List.of(new SimpleGrantedAuthority("ROLE_STAFF"));
        };
    }

    public java.time.Instant getTokensValidAfter() {
        return tokensValidAfter;
    }

    public boolean isOwner() {
        return OWNER.equals(role);
    }

    public boolean isAdmin() {
        return ADMIN.equals(role);
    }

    public Long getStaffId() { return staffId; }
    public Long getBusinessId() { return businessId; }
    public String getRole() { return role; }

    @Override
    public String getPassword() { return password; }

    @Override
    public String getUsername() { return email; }

    @Override
    public boolean isEnabled() { return enabled; }
}
