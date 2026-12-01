package com.bunyaminbanazili.berberrandevusistemi.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/** Kullanılmış yenileme jetonunun kaydı; tekrar kullanım ve aile iptali için. */
@Entity
@Table(name = "used_refresh_tokens")
public class UsedRefreshToken {

    @Id
    @Column(name = "jti", length = 36, nullable = false)
    private String jti;

    @Column(name = "family", length = 36, nullable = false)
    private String family;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Column(name = "revoked", nullable = false)
    private boolean revoked;

    protected UsedRefreshToken() {
    }

    public UsedRefreshToken(String jti, String family, LocalDateTime expiresAt, boolean revoked) {
        this.jti = jti;
        this.family = family;
        this.expiresAt = expiresAt;
        this.revoked = revoked;
    }

    public String getJti() {
        return jti;
    }

    public void setJti(String jti) {
        this.jti = jti;
    }

    public String getFamily() {
        return family;
    }

    public void setFamily(String family) {
        this.family = family;
    }

    public LocalDateTime getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(LocalDateTime expiresAt) {
        this.expiresAt = expiresAt;
    }

    public boolean isRevoked() {
        return revoked;
    }

    public void setRevoked(boolean revoked) {
        this.revoked = revoked;
    }
}
