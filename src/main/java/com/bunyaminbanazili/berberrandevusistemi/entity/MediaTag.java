package com.bunyaminbanazili.berberrandevusistemi.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.Objects;

/** Medya URL'sine bağlı hizmet etiketi ve kısa başlık. */
@Entity
@Table(name = "media_tags")
@IdClass(MediaTag.Key.class)
public class MediaTag {

    @Id
    @Column(name = "business_id", nullable = false)
    private Long businessId;

    @Id
    @Column(name = "url", length = 500, nullable = false)
    private String url;

    @Column(name = "service_id")
    private Long serviceId;

    @Column(name = "caption", length = 80)
    private String caption;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected MediaTag() {
    }

    public MediaTag(Long businessId, String url, Long serviceId, String caption, LocalDateTime updatedAt) {
        this.businessId = businessId;
        this.url = url;
        this.serviceId = serviceId;
        this.caption = caption;
        this.updatedAt = updatedAt;
    }

    public Long getBusinessId() {
        return businessId;
    }

    public void setBusinessId(Long businessId) {
        this.businessId = businessId;
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }

    public Long getServiceId() {
        return serviceId;
    }

    public void setServiceId(Long serviceId) {
        this.serviceId = serviceId;
    }

    public String getCaption() {
        return caption;
    }

    public void setCaption(String caption) {
        this.caption = caption;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }

    public static class Key implements Serializable {
        private Long businessId;
        private String url;

        public Key() {
        }

        public Key(Long businessId, String url) {
            this.businessId = businessId;
            this.url = url;
        }

        public Long getBusinessId() {
            return businessId;
        }

        public void setBusinessId(Long businessId) {
            this.businessId = businessId;
        }

        public String getUrl() {
            return url;
        }

        public void setUrl(String url) {
            this.url = url;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            Key key = (Key) o;
            return Objects.equals(businessId, key.businessId) && Objects.equals(url, key.url);
        }

        @Override
        public int hashCode() {
            return Objects.hash(businessId, url);
        }
    }
}
