package com.bunyaminbanazili.berberrandevusistemi.entity;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * WhatsApp mesajı istemeyen numara (müşteri "Bildirim istemiyorum" dedi).
 * Numara bazında, tüm işletmeler için geçerli.
 */
@Entity
@Table(name = "whatsapp_opt_outs")
public class WhatsAppOptOut {

    @Id
    @Column(length = 20)
    private String phone;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public WhatsAppOptOut() {
    }

    public WhatsAppOptOut(String phone, LocalDateTime createdAt) {
        this.phone = phone;
        this.createdAt = createdAt;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
