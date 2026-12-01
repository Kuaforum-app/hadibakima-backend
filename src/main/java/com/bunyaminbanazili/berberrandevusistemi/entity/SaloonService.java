package com.bunyaminbanazili.berberrandevusistemi.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.Set;

/** İşletmeye ait hizmet. Her işletme kendi adını, fiyatını ve süresini belirler. */
@Entity
@Table(name = "saloon_services",
        uniqueConstraints = @UniqueConstraint(name = "uk_service_business_name", columnNames = {"business_id", "name"}))
public class SaloonService {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "business_id", nullable = false)
    private Business business;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(length = 1000)
    private String description;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal price;

    /** Tahmini süre (dakika, isteğe bağlı). Online istekte müsait saat bu sürelerin toplamıyla aranır; asıl süreyi berber onaylarken belirler. */
    private Integer durationMinutes;

    /** Silinen hizmet geçmiş randevularda görünmeye devam etsin diye kayıt silinmez, pasif yapılır. */
    @Column(nullable = false)
    private boolean active = true;

    @Column(nullable = false)
    private int sortOrder = 0;

    /** Kombo hizmetin içindeki hizmetler (aynı işletmeden). Boş = kombo değil. */
    @ElementCollection
    @CollectionTable(name = "service_includes", joinColumns = @JoinColumn(name = "service_id"))
    @Column(name = "included_service_id")
    private Set<Long> includedServiceIds = new HashSet<>();

    @Column(name = "image_url", length = 255)
    private String imageUrl;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Business getBusiness() { return business; }
    public void setBusiness(Business business) { this.business = business; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public BigDecimal getPrice() { return price; }
    public void setPrice(BigDecimal price) { this.price = price; }
    public Integer getDurationMinutes() { return durationMinutes; }
    public void setDurationMinutes(Integer durationMinutes) { this.durationMinutes = durationMinutes; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public int getSortOrder() { return sortOrder; }
    public void setSortOrder(int sortOrder) { this.sortOrder = sortOrder; }
    public Set<Long> getIncludedServiceIds() { return includedServiceIds; }
    public void setIncludedServiceIds(Set<Long> includedServiceIds) { this.includedServiceIds = includedServiceIds; }
    public String getImageUrl() { return imageUrl; }
    public void setImageUrl(String imageUrl) { this.imageUrl = imageUrl; }
}
