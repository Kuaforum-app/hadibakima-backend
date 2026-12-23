package com.bunyaminbanazili.berberrandevusistemi.entity;

import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentSource;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus;
import jakarta.persistence.*;
import org.hibernate.annotations.DynamicUpdate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Randevu. Müşterinin hesabı yoktur; ad soyad + telefon randevunun üzerinde tutulur.
 * Müşteri randevusunu manageToken içeren link ile görüntüler / iptal eder.
 * Online istekte süre geçici olarak 1 saattir; berber onaylarken gerçek süreyi belirler (en az 30 dk).
 */
/* Yalnız değişen sütun yazılır: hatırlatma işi o sırada gelen onayı/iptali eski durumla ezmesin. */
@Entity
@DynamicUpdate
@Table(name = "appointments", indexes = {
        @Index(name = "idx_appt_staff_start", columnList = "staff_id,start_time"),
        @Index(name = "idx_appt_business_start", columnList = "business_id,start_time"),
        @Index(name = "idx_appt_business_phone", columnList = "business_id,customer_phone")
})
public class Appointment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "business_id", nullable = false)
    private Business business;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "staff_id", nullable = false)
    private Staff staff;

    @Column(nullable = false)
    private String customerName;

    /** Normalize edilmiş telefon (5XXXXXXXXX). Manuel randevuda boş olabilir. */
    @Column(name = "customer_phone", length = 20)
    private String customerPhone;

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "appointment_services",
            joinColumns = @JoinColumn(name = "appointment_id"),
            inverseJoinColumns = @JoinColumn(name = "service_id"))
    private List<SaloonService> services = new ArrayList<>();

    @Column(name = "start_time", nullable = false)
    private LocalDateTime startTime;

    @Column(name = "end_time", nullable = false)
    private LocalDateTime endTime;

    @Column(nullable = false)
    private Integer durationMinutes;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal totalPrice;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AppointmentStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AppointmentSource source;

    @Column(length = 1000)
    private String note;

    /** Berberin isteği reddederken yazdığı (isteğe bağlı) açıklama; müşteriye gösterilir. */
    @Column(length = 300)
    private String rejectReason;

    /** Müşterinin randevusunu yönetme linkindeki gizli anahtar. */
    @Column(nullable = false, unique = true, length = 64)
    private String manageToken;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    /**
     * Müşteri belirli bir berber seçtiyse true. "Fark etmez" seçtiyse false: istek geçici olarak işletme
     * sahibinin üzerinde durur, sahip onaylarken berberi atar (o zaman true olur).
     */
    @Column(nullable = false)
    private boolean staffAssigned = true;

    /** Bekleyen istek için berbere "hâlâ yanıt bekliyor" hatırlatması gönderildiği an (bir kez gönderilir). */
    private LocalDateTime reminderSentAt;

    /** Onaylı randevu için personele "2 saat sonra" hatırlatmasının gönderildiği randevu saati. Saat değişirse yeniden gönderilir. */
    private LocalDateTime staffReminderFor;

    /** İşletmenin müşteriye hatırlatma gönderdiğini işaretlediği an (WhatsApp, uygulama dışında). */
    private LocalDateTime customerRemindedAt;

    /** Müşteriye önerilen yeni başlangıç saati (onay beklerken). */
    @Column(name = "proposed_start_time")
    private LocalDateTime proposedStartTime;

    /** Müşteriye önerilen yeni bitiş saati. */
    @Column(name = "proposed_end_time")
    private LocalDateTime proposedEndTime;

    /** Önerinin atandığı berber. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "proposed_staff_id")
    private Staff proposedStaff;

    /** Önerinin oluşturulduğu an. */
    @Column(name = "proposed_at")
    private LocalDateTime proposedAt;

    /** Önerinin geçerlilik süresi. */
    @Column(name = "proposal_expires_at")
    private LocalDateTime proposalExpiresAt;

    /** Müşteri randevu formunda "WhatsApp'tan mesaj istemiyorum" dedi: bu randevu için mesaj gitmez. */
    @Column(name = "whatsapp_opt_out", nullable = false)
    private boolean whatsappOptOut = false;

    /** Müşterinin WhatsApp düğme cevabı: GELIYORUM, GELEMIYORUM, BASKA_GUN (yoksa null). */
    @Column(name = "customer_reply", length = 20)
    private String customerReply;

    /** Cevabın verildiği randevu saati; randevu taşınırsa eşleşmez ve cevap geçersiz sayılır. */
    @Column(name = "customer_reply_for")
    private LocalDateTime customerReplyFor;

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Business getBusiness() { return business; }
    public void setBusiness(Business business) { this.business = business; }
    public Staff getStaff() { return staff; }
    public void setStaff(Staff staff) { this.staff = staff; }
    public String getCustomerName() { return customerName; }
    public void setCustomerName(String customerName) { this.customerName = customerName; }
    public String getCustomerPhone() { return customerPhone; }
    public void setCustomerPhone(String customerPhone) { this.customerPhone = customerPhone; }
    public List<SaloonService> getServices() { return services; }
    public void setServices(List<SaloonService> services) { this.services = services; }
    public LocalDateTime getStartTime() { return startTime; }
    public void setStartTime(LocalDateTime startTime) { this.startTime = startTime; }
    public LocalDateTime getEndTime() { return endTime; }
    public void setEndTime(LocalDateTime endTime) { this.endTime = endTime; }
    public Integer getDurationMinutes() { return durationMinutes; }
    public void setDurationMinutes(Integer durationMinutes) { this.durationMinutes = durationMinutes; }
    public BigDecimal getTotalPrice() { return totalPrice; }
    public void setTotalPrice(BigDecimal totalPrice) { this.totalPrice = totalPrice; }
    public AppointmentStatus getStatus() { return status; }
    public void setStatus(AppointmentStatus status) { this.status = status; }
    public AppointmentSource getSource() { return source; }
    public void setSource(AppointmentSource source) { this.source = source; }
    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }
    public String getManageToken() { return manageToken; }
    public void setManageToken(String manageToken) { this.manageToken = manageToken; }
    public String getRejectReason() { return rejectReason; }
    public void setRejectReason(String rejectReason) { this.rejectReason = rejectReason; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public boolean isStaffAssigned() { return staffAssigned; }
    public void setStaffAssigned(boolean staffAssigned) { this.staffAssigned = staffAssigned; }
    public LocalDateTime getReminderSentAt() { return reminderSentAt; }
    public void setReminderSentAt(LocalDateTime reminderSentAt) { this.reminderSentAt = reminderSentAt; }
    public LocalDateTime getStaffReminderFor() { return staffReminderFor; }
    public void setStaffReminderFor(LocalDateTime staffReminderFor) { this.staffReminderFor = staffReminderFor; }
    public LocalDateTime getCustomerRemindedAt() { return customerRemindedAt; }
    public void setCustomerRemindedAt(LocalDateTime customerRemindedAt) { this.customerRemindedAt = customerRemindedAt; }

    /** Önerilen yeni başlangıç saati. */
    public LocalDateTime getProposedStartTime() { return proposedStartTime; }
    public void setProposedStartTime(LocalDateTime proposedStartTime) { this.proposedStartTime = proposedStartTime; }

    /** Önerilen yeni bitiş saati. */
    public LocalDateTime getProposedEndTime() { return proposedEndTime; }
    public void setProposedEndTime(LocalDateTime proposedEndTime) { this.proposedEndTime = proposedEndTime; }

    /** Önerinin atandığı berber. */
    public Staff getProposedStaff() { return proposedStaff; }
    public void setProposedStaff(Staff proposedStaff) { this.proposedStaff = proposedStaff; }

    /** Önerinin oluşturulduğu an. */
    public LocalDateTime getProposedAt() { return proposedAt; }
    public void setProposedAt(LocalDateTime proposedAt) { this.proposedAt = proposedAt; }

    /** Önerinin geçerlilik süresi. */
    public LocalDateTime getProposalExpiresAt() { return proposalExpiresAt; }
    public void setProposalExpiresAt(LocalDateTime proposalExpiresAt) { this.proposalExpiresAt = proposalExpiresAt; }

    /**
     * Bu randevu için bekleyen bir saat önerisi var mı?
     */
    public boolean hasProposal() {
        return proposedStartTime != null;
    }

    /**
     * Bekleyen öneriyi temizler (tüm öneri alanlarını null yapar).
     */
    public void clearProposal() {
        this.proposedStartTime = null;
        this.proposedEndTime = null;
        this.proposedStaff = null;
        this.proposedAt = null;
        this.proposalExpiresAt = null;
    }

    public boolean isWhatsappOptOut() { return whatsappOptOut; }
    public void setWhatsappOptOut(boolean whatsappOptOut) { this.whatsappOptOut = whatsappOptOut; }

    public String getCustomerReply() { return customerReply; }
    public void setCustomerReply(String customerReply) { this.customerReply = customerReply; }

    public LocalDateTime getCustomerReplyFor() { return customerReplyFor; }
    public void setCustomerReplyFor(LocalDateTime customerReplyFor) { this.customerReplyFor = customerReplyFor; }
}
