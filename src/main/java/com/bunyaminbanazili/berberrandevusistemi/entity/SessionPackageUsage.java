package com.bunyaminbanazili.berberrandevusistemi.entity;

import jakarta.persistence.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "session_package_usages")
public class SessionPackageUsage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "package_id", nullable = false)
    private SessionPackage sessionPackage;

    @Column(name = "business_id", nullable = false)
    private Long businessId;

    @Column(name = "session_number", nullable = false)
    private int sessionNumber;

    @Column(name = "used_at", nullable = false)
    private LocalDateTime usedAt;

    @Column(name = "staff_id")
    private Long staffId;

    @Column(name = "staff_name", length = 120)
    private String staffName;

    @Column(name = "appointment_id")
    private Long appointmentId;

    @Column(length = 300)
    private String note;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public SessionPackage getSessionPackage() { return sessionPackage; }
    public void setSessionPackage(SessionPackage sessionPackage) { this.sessionPackage = sessionPackage; }
    public Long getBusinessId() { return businessId; }
    public void setBusinessId(Long businessId) { this.businessId = businessId; }
    public int getSessionNumber() { return sessionNumber; }
    public void setSessionNumber(int sessionNumber) { this.sessionNumber = sessionNumber; }
    public LocalDateTime getUsedAt() { return usedAt; }
    public void setUsedAt(LocalDateTime usedAt) { this.usedAt = usedAt; }
    public Long getStaffId() { return staffId; }
    public void setStaffId(Long staffId) { this.staffId = staffId; }
    public String getStaffName() { return staffName; }
    public void setStaffName(String staffName) { this.staffName = staffName; }
    public Long getAppointmentId() { return appointmentId; }
    public void setAppointmentId(Long appointmentId) { this.appointmentId = appointmentId; }
    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }
}
