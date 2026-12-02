package com.bunyaminbanazili.berberrandevusistemi.entity;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * Berberin telefonunun bildirim adresi (Expo push token, "ExponentPushToken[...]").
 * Bir berberin birden fazla cihazı olabilir; bir cihaz aynı anda tek hesaba bağlıdır.
 */
@Entity
@Table(name = "device_tokens", indexes = @Index(name = "idx_device_staff", columnList = "staff_id"))
public class DeviceToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "staff_id", nullable = false)
    private Staff staff;

    @Column(nullable = false, unique = true, length = 255)
    private String token;

    /** android / ios */
    @Column(length = 20)
    private String platform;

    @Column(nullable = false)
    private LocalDateTime updatedAt;

    /** Mobil uygulamanın kurulum kimliği; eski kayıtlarda null olabilir. */
    @Column(name = "installation_id", length = 64)
    private String installationId;

    public Long getId() { return id; }
    public Staff getStaff() { return staff; }
    public void setStaff(Staff staff) { this.staff = staff; }
    public String getToken() { return token; }
    public void setToken(String token) { this.token = token; }
    public String getPlatform() { return platform; }
    public void setPlatform(String platform) { this.platform = platform; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
    public String getInstallationId() { return installationId; }
    public void setInstallationId(String installationId) { this.installationId = installationId; }
}
