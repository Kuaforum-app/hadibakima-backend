package com.bunyaminbanazili.berberrandevusistemi.entity;

import com.bunyaminbanazili.berberrandevusistemi.enums.StaffRole;
import jakarta.persistence.*;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.*;

/** İşletmede çalışan berber. İşletme sahibi de role=OWNER olan bir çalışandır. */
@Entity
@Table(name = "staff")
public class Staff {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "business_id", nullable = false)
    private Business business;

    @Column(nullable = false)
    private String fullName;

    /** Giriş için kullanılır, tüm platformda benzersizdir. */
    @Column(nullable = false, unique = true)
    private String email;

    @Column(nullable = false)
    private String password;

    private String phoneNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StaffRole role = StaffRole.STAFF;

    /** Örn: "Usta Berber", "Kadın Kuaförü" */
    private String title;

    @Column(length = 2000)
    private String bio;

    private String avatarUrl;
    private Integer experienceYears;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "staff_certificates", joinColumns = @JoinColumn(name = "staff_id"))
    @OrderColumn(name = "sort_index")
    @Column(name = "certificate", length = 500)
    private List<String> certificates = new ArrayList<>();

    /** Berberin yaptığı işlerin fotoğrafları ("sanatını konuştursun"). */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "staff_portfolio", joinColumns = @JoinColumn(name = "staff_id"))
    @OrderColumn(name = "sort_index")
    @Column(name = "url", length = 500)
    private List<String> portfolioImages = new ArrayList<>();

    /** Boşsa işletmenin saatleri geçerlidir. */
    private LocalTime workStartTime;
    private LocalTime workEndTime;

    /** İşletmenin kapalı günlerine ek olarak bu berberin izinli günleri (1=Pzt ... 7=Paz). */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "staff_off_days", joinColumns = @JoinColumn(name = "staff_id"))
    @Column(name = "day_of_week")
    private Set<Integer> offDays = new HashSet<>();

    /** Bu berberin yapabildiği hizmetler. */
    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(name = "staff_services",
            joinColumns = @JoinColumn(name = "staff_id"),
            inverseJoinColumns = @JoinColumn(name = "service_id"))
    private Set<SaloonService> services = new HashSet<>();

    /** Pasif çalışan giriş yapamaz ve müşteriye gösterilmez. */
    @Column(nullable = false)
    private boolean active = true;

    @Column(nullable = false)
    private int sortOrder = 0;

    /** E-postasını kodla doğruladığı an (boşsa doğrulanmamış). */
    private LocalDateTime emailVerifiedAt;

    /** Şifre sıfırlanınca güncellenir: bu andan önce verilmiş tüm oturumlar (token) geçersiz olur. */
    private LocalDateTime credentialsChangedAt;

    /** Son giriş / oturum yenileme (yönetici panelinde "kullanıyor mu" için). */
    private LocalDateTime lastSeenAt;

    /** Google ile giriş bağlandıysa Google hesabının kalıcı kimliği ({@code sub}). */
    @Column(unique = true)
    private String googleSubject;

    /** Apple ile giriş bağlandıysa Apple hesabının kalıcı kimliği ({@code sub}). */
    @Column(unique = true)
    private String appleSubject;

    /** Apple hesap silme jeton iptali (App Store 5.1.1(v)) için Apple yenileme jetonu. */
    @Column(name = "apple_refresh_token", length = 512)
    private String appleRefreshToken;

    public boolean isOwner() {
        return role == StaffRole.OWNER;
    }

    public boolean canPerform(SaloonService service) {
        return services.stream().anyMatch(s -> s.getId().equals(service.getId()));
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Business getBusiness() { return business; }
    public void setBusiness(Business business) { this.business = business; }
    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
    public String getPhoneNumber() { return phoneNumber; }
    public void setPhoneNumber(String phoneNumber) { this.phoneNumber = phoneNumber; }
    public StaffRole getRole() { return role; }
    public void setRole(StaffRole role) { this.role = role; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getBio() { return bio; }
    public void setBio(String bio) { this.bio = bio; }
    public String getAvatarUrl() { return avatarUrl; }
    public void setAvatarUrl(String avatarUrl) { this.avatarUrl = avatarUrl; }
    public Integer getExperienceYears() { return experienceYears; }
    public void setExperienceYears(Integer experienceYears) { this.experienceYears = experienceYears; }
    public List<String> getCertificates() { return certificates; }
    public void setCertificates(List<String> certificates) { this.certificates = certificates; }
    public List<String> getPortfolioImages() { return portfolioImages; }
    public void setPortfolioImages(List<String> portfolioImages) { this.portfolioImages = portfolioImages; }
    public LocalTime getWorkStartTime() { return workStartTime; }
    public void setWorkStartTime(LocalTime workStartTime) { this.workStartTime = workStartTime; }
    public LocalTime getWorkEndTime() { return workEndTime; }
    public void setWorkEndTime(LocalTime workEndTime) { this.workEndTime = workEndTime; }
    public Set<Integer> getOffDays() { return offDays; }
    public void setOffDays(Set<Integer> offDays) { this.offDays = offDays; }
    public Set<SaloonService> getServices() { return services; }
    public void setServices(Set<SaloonService> services) { this.services = services; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public int getSortOrder() { return sortOrder; }
    public void setSortOrder(int sortOrder) { this.sortOrder = sortOrder; }

    public LocalDateTime getEmailVerifiedAt() { return emailVerifiedAt; }
    public void setEmailVerifiedAt(LocalDateTime emailVerifiedAt) { this.emailVerifiedAt = emailVerifiedAt; }
    public boolean isEmailVerified() { return emailVerifiedAt != null; }
    public LocalDateTime getCredentialsChangedAt() { return credentialsChangedAt; }
    public void setCredentialsChangedAt(LocalDateTime credentialsChangedAt) { this.credentialsChangedAt = credentialsChangedAt; }
    public LocalDateTime getLastSeenAt() { return lastSeenAt; }
    public void setLastSeenAt(LocalDateTime lastSeenAt) { this.lastSeenAt = lastSeenAt; }
    public String getGoogleSubject() { return googleSubject; }
    public void setGoogleSubject(String googleSubject) { this.googleSubject = googleSubject; }
    public String getAppleSubject() { return appleSubject; }
    public void setAppleSubject(String appleSubject) { this.appleSubject = appleSubject; }
    public String getAppleRefreshToken() { return appleRefreshToken; }
    public void setAppleRefreshToken(String appleRefreshToken) { this.appleRefreshToken = appleRefreshToken; }
}
