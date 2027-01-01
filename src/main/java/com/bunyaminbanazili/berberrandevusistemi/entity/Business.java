package com.bunyaminbanazili.berberrandevusistemi.entity;

import com.bunyaminbanazili.berberrandevusistemi.enums.BusinessAudience;
import com.bunyaminbanazili.berberrandevusistemi.enums.BusinessCategory;
import com.bunyaminbanazili.berberrandevusistemi.enums.SubscriptionPlan;
import jakarta.persistence.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.*;

/**
 * Aboneliği olan işletme (kiracı). Her işletmenin kendi slug'ı, QR kodu, hizmetleri ve çalışanları vardır.
 * DynamicUpdate: yalnız değişen sütun yazılır; profil kaydı, aynı anda uzayan abonelik tarihini eskisiyle ezmesin.
 */
@Entity
@Table(name = "businesses")
@org.hibernate.annotations.DynamicUpdate
public class Business {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    /** QR ve linkte kullanılan benzersiz ad. Örn: usta-berber -> {publicBaseUrl}/b/usta-berber */
    @Column(nullable = false, unique = true, length = 80)
    private String slug;

    private String phoneNumber;
    private String address;

    @Column(length = 2000)
    private String bio;

    /** WhatsApp hatırlatma mesajının sonuna eklenecek kısa işletme notu (isteğe bağlı). */
    @Column(name = "reminder_note", length = 300)
    private String reminderNote;

    private String avatarUrl;
    private String coverImageUrl;
    private String coverColor;
    private String instagramUrl;

    private Double latitude;
    private Double longitude;

    /** İşletme türü (web listesi filtresi). Eski kayıtlarda null. */
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private BusinessCategory category;

    /** Hizmet verilen kitle: kadın / erkek / karma. Eski kayıtlarda null. */
    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private BusinessAudience audience;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "business_gallery", joinColumns = @JoinColumn(name = "business_id"))
    @OrderColumn(name = "sort_index")
    @Column(name = "url", length = 500)
    private List<String> galleryImages = new ArrayList<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "business_videos", joinColumns = @JoinColumn(name = "business_id"))
    @OrderColumn(name = "sort_index")
    @Column(name = "url", length = 500)
    private List<String> videos = new ArrayList<>();

    /** İşletmenin genel çalışma saatleri. Çalışan kendi saatini ayrıca belirleyebilir. */
    @Column(nullable = false)
    private LocalTime workStartTime = LocalTime.of(9, 0);

    @Column(nullable = false)
    private LocalTime workEndTime = LocalTime.of(19, 0);

    /** İşletmenin kapalı olduğu günler (1=Pazartesi ... 7=Pazar). */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "business_closed_days", joinColumns = @JoinColumn(name = "business_id"))
    @Column(name = "day_of_week")
    private Set<Integer> closedDays = new HashSet<>();

    /** Deneme sürümünde mi (kendi kaydolan işletme). Ödeme alınıp abonelik uzatılınca false olur. */
    @Column(nullable = false)
    private boolean trial = false;

    /** Abonelik paketi (personel/video/istatistik sınırları). */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SubscriptionPlan plan = SubscriptionPlan.PRO;

    /** Platform yöneticisi işletmeyi tamamen durdurabilir. */
    @Column(nullable = false)
    private boolean active = true;

    /**
     * Müşteri sayfası yayında mı. Uygulamadan kaydolan işletme, sahibi e-postasını doğrulayınca yayına girer
     * (sahte kayıtlar müşteriye görünmesin). Yöneticinin açtığı işletmeler direkt yayındadır.
     */
    @Column(nullable = false)
    private boolean published = false;

    /** İşletme müşterilerine WhatsApp onay/hatırlatma mesajı gitsin mi (işletme ayarlardan kapatabilir). */
    @Column(name = "whatsapp_enabled", nullable = false)
    private boolean whatsappEnabled = true;

    /** Yıllık abonelik bitiş günü (bu gün dahil geçerli). */
    private LocalDate subscriptionEndsAt;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    /** Yöneticinin "tekrar ara" tarihi (satış / destek takibi). */
    private LocalDate followUpOn;

    @OneToMany(mappedBy = "business")
    @OrderBy("id ASC")
    private List<Staff> staff = new ArrayList<>();

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = LocalDateTime.now();
    }

    /** Abonelik geçerli ve işletme aktif mi? */
    public boolean isOpenForBooking(LocalDate today) {
        return active && subscriptionEndsAt != null && !subscriptionEndsAt.isBefore(today);
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getSlug() { return slug; }
    public void setSlug(String slug) { this.slug = slug; }
    public String getPhoneNumber() { return phoneNumber; }
    public void setPhoneNumber(String phoneNumber) { this.phoneNumber = phoneNumber; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public String getBio() { return bio; }
    public void setBio(String bio) { this.bio = bio; }
    public String getReminderNote() { return reminderNote; }
    public void setReminderNote(String reminderNote) { this.reminderNote = reminderNote; }
    public String getAvatarUrl() { return avatarUrl; }
    public void setAvatarUrl(String avatarUrl) { this.avatarUrl = avatarUrl; }
    public String getCoverImageUrl() { return coverImageUrl; }
    public void setCoverImageUrl(String coverImageUrl) { this.coverImageUrl = coverImageUrl; }
    public String getCoverColor() { return coverColor; }
    public void setCoverColor(String coverColor) { this.coverColor = coverColor; }
    public String getInstagramUrl() { return instagramUrl; }
    public void setInstagramUrl(String instagramUrl) { this.instagramUrl = instagramUrl; }
    public Double getLatitude() { return latitude; }
    public void setLatitude(Double latitude) { this.latitude = latitude; }
    public BusinessCategory getCategory() { return category; }
    public void setCategory(BusinessCategory category) { this.category = category; }
    public BusinessAudience getAudience() { return audience; }
    public void setAudience(BusinessAudience audience) { this.audience = audience; }
    public Double getLongitude() { return longitude; }
    public void setLongitude(Double longitude) { this.longitude = longitude; }
    public List<String> getGalleryImages() { return galleryImages; }
    public void setGalleryImages(List<String> galleryImages) { this.galleryImages = galleryImages; }
    public List<String> getVideos() { return videos; }
    public void setVideos(List<String> videos) { this.videos = videos; }
    public LocalTime getWorkStartTime() { return workStartTime; }
    public void setWorkStartTime(LocalTime workStartTime) { this.workStartTime = workStartTime; }
    public LocalTime getWorkEndTime() { return workEndTime; }
    public void setWorkEndTime(LocalTime workEndTime) { this.workEndTime = workEndTime; }
    public Set<Integer> getClosedDays() { return closedDays; }
    public void setClosedDays(Set<Integer> closedDays) { this.closedDays = closedDays; }
    public boolean isTrial() { return trial; }
    public void setTrial(boolean trial) { this.trial = trial; }
    public SubscriptionPlan getPlan() { return plan; }
    public void setPlan(SubscriptionPlan plan) { this.plan = plan; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public LocalDate getSubscriptionEndsAt() { return subscriptionEndsAt; }
    public void setSubscriptionEndsAt(LocalDate subscriptionEndsAt) { this.subscriptionEndsAt = subscriptionEndsAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDate getFollowUpOn() { return followUpOn; }
    public void setFollowUpOn(LocalDate followUpOn) { this.followUpOn = followUpOn; }
    public List<Staff> getStaff() { return staff; }

    public boolean isPublished() { return published; }
    public void setPublished(boolean published) { this.published = published; }

    public boolean isWhatsappEnabled() { return whatsappEnabled; }
    public void setWhatsappEnabled(boolean whatsappEnabled) { this.whatsappEnabled = whatsappEnabled; }

    /** Profil tamamlama kartını sahip kapattı mı; null = açık. */
    public LocalDateTime getProfileHintDismissedAt() { return profileHintDismissedAt; }
    public void setProfileHintDismissedAt(LocalDateTime profileHintDismissedAt) { this.profileHintDismissedAt = profileHintDismissedAt; }

    private LocalDateTime profileHintDismissedAt;
}
