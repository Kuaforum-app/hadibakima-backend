package com.bunyaminbanazili.berberrandevusistemi.entity;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/** Müşteriye ya da işletme sahibine giden WhatsApp/e-posta mesajının kaydı; aynı randevuya/bitiş gününe aynı tür mesajın tekrarını önler ve Meta teslim/okundu bilgisini saklar. */
@Entity
@Table(name = "customer_messages")
public class CustomerMessage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "business_id", nullable = false)
    private Long businessId;

    @Column(name = "appointment_id")
    private Long appointmentId;

    /** Mesaj türü: CONFIRMATION, REMINDER_DAY, REMINDER_2H, REPLY, RENEWAL_7, RENEWAL_1. */
    @Column(nullable = false, length = 30)
    private String type;

    /** Mesajın gönderildiği andaki randevu başlangıcı (randevu taşınınca yeni saat için tekrar gönderilebilsin). */
    @Column(name = "appointment_start")
    private LocalDateTime appointmentStart;

    @Column(name = "wa_message_id", length = 128)
    private String waMessageId;

    /** Mesaj durumu: PENDING, SENDING, SENT, DELIVERED, READ, FAILED, MAILED, SKIPPED. */
    @Column(nullable = false, length = 20)
    private String status;

    @Column(length = 300)
    private String error;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public Long getId() { return id; }
    public Long getBusinessId() { return businessId; }
    public void setBusinessId(Long businessId) { this.businessId = businessId; }
    public Long getAppointmentId() { return appointmentId; }
    public void setAppointmentId(Long appointmentId) { this.appointmentId = appointmentId; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public LocalDateTime getAppointmentStart() { return appointmentStart; }
    public void setAppointmentStart(LocalDateTime appointmentStart) { this.appointmentStart = appointmentStart; }
    public String getWaMessageId() { return waMessageId; }
    public void setWaMessageId(String waMessageId) { this.waMessageId = waMessageId; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getError() { return error; }
    public void setError(String error) { this.error = error; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
