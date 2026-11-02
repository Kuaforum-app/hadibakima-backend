package com.bunyaminbanazili.berberrandevusistemi.entity;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/** Çalışan daveti: kodla katılan berber bu işletmeye STAFF olarak bağlanır. */
@Entity
@Table(name = "staff_invites")
public class StaffInvite {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "business_id", nullable = false)
    private Business business;

    /** Büyük harf + rakam, tiresiz (ör. K7M42P). Gösterirken K7M-42P. */
    @Column(nullable = false, unique = true, length = 12)
    private String code;

    /** Sahibin yazdığı isim (isteğe bağlı); katılım ekranında öneri olarak doldurulur. */
    @Column(length = 80)
    private String fullName;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    @Column(nullable = false)
    private LocalDateTime expiresAt;

    private LocalDateTime usedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "used_by_id")
    private Staff usedBy;

    private LocalDateTime canceledAt;

    public boolean isUsable(LocalDateTime now) {
        return usedAt == null && canceledAt == null && expiresAt.isAfter(now);
    }

    public Long getId() { return id; }
    public Business getBusiness() { return business; }
    public void setBusiness(Business business) { this.business = business; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getExpiresAt() { return expiresAt; }
    public void setExpiresAt(LocalDateTime expiresAt) { this.expiresAt = expiresAt; }
    public LocalDateTime getUsedAt() { return usedAt; }
    public void setUsedAt(LocalDateTime usedAt) { this.usedAt = usedAt; }
    public Staff getUsedBy() { return usedBy; }
    public void setUsedBy(Staff usedBy) { this.usedBy = usedBy; }
    public LocalDateTime getCanceledAt() { return canceledAt; }
    public void setCanceledAt(LocalDateTime canceledAt) { this.canceledAt = canceledAt; }
}
