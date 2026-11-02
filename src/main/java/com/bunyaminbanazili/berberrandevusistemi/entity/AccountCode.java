package com.bunyaminbanazili.berberrandevusistemi.entity;

import com.bunyaminbanazili.berberrandevusistemi.enums.CodePurpose;
import jakarta.persistence.*;

import java.time.LocalDateTime;

/** E-postayla gönderilen tek kullanımlık kod. Kodun kendisi saklanmaz, sadece SHA-256 özeti tutulur. */
@Entity
@Table(name = "account_codes", indexes = @Index(name = "idx_code_staff_purpose", columnList = "staff_id,purpose"))
public class AccountCode {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "staff_id", nullable = false)
    private Staff staff;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CodePurpose purpose;

    @Column(nullable = false, length = 64)
    private String codeHash;

    @Column(nullable = false)
    private LocalDateTime expiresAt;

    /** Yanlış deneme sayısı; sınır aşılınca kod geçersizleşir (tahmin edilmesin). */
    @Column(nullable = false)
    private int attempts = 0;

    /** Kullanıldığı ya da yenisi istendiği için geçersiz kılındığı an. */
    private LocalDateTime usedAt;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    public Long getId() { return id; }
    public Staff getStaff() { return staff; }
    public void setStaff(Staff staff) { this.staff = staff; }
    public CodePurpose getPurpose() { return purpose; }
    public void setPurpose(CodePurpose purpose) { this.purpose = purpose; }
    public String getCodeHash() { return codeHash; }
    public void setCodeHash(String codeHash) { this.codeHash = codeHash; }
    public LocalDateTime getExpiresAt() { return expiresAt; }
    public void setExpiresAt(LocalDateTime expiresAt) { this.expiresAt = expiresAt; }
    public int getAttempts() { return attempts; }
    public void setAttempts(int attempts) { this.attempts = attempts; }
    public LocalDateTime getUsedAt() { return usedAt; }
    public void setUsedAt(LocalDateTime usedAt) { this.usedAt = usedAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
