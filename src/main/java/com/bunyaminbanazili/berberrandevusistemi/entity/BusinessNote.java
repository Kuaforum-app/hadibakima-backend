package com.bunyaminbanazili.berberrandevusistemi.entity;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/** Yoneticinin isletme hakkindaki notu (aradim, odeyecek...). */
@Entity
@Table(name = "business_notes")
public class BusinessNote {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "business_id", nullable = false)
    private Long businessId;

    @Column(name = "text", nullable = false, length = 1000)
    private String text;

    @Column(name = "created_by", nullable = false)
    private String createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getBusinessId() { return businessId; }
    public void setBusinessId(Long businessId) { this.businessId = businessId; }
    public String getText() { return text; }
    public void setText(String text) { this.text = text; }
    public String getCreatedBy() { return createdBy; }
    public void setCreatedBy(String createdBy) { this.createdBy = createdBy; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
