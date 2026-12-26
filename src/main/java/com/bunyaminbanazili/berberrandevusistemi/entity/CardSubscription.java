package com.bunyaminbanazili.berberrandevusistemi.entity;

import com.bunyaminbanazili.berberrandevusistemi.enums.BillingPeriod;
import com.bunyaminbanazili.berberrandevusistemi.enums.CardSubscriptionStatus;
import com.bunyaminbanazili.berberrandevusistemi.enums.SubscriptionPlan;
import jakarta.persistence.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Kartla otomatik abonelik kaydı. İşletme silinse de satır kalır (iptal iyzico'da bitene kadar unutulmasın).
 * DynamicUpdate: yalnız değişen sütun yazılır; kart değiştirme ile saatlik iş aynı anda çalışırsa birbirini ezmesin.
 */
@Entity
@Table(name = "card_subscriptions")
@org.hibernate.annotations.DynamicUpdate
public class CardSubscription {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "business_id")
    private Long businessId;

    @Enumerated(EnumType.STRING)
    @Column(name = "plan", nullable = false, length = 20)
    private SubscriptionPlan plan;

    @Enumerated(EnumType.STRING)
    @Column(name = "billing_period", nullable = false, length = 10)
    private BillingPeriod period;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private CardSubscriptionStatus status;

    @Column(name = "form_token", nullable = false, length = 100)
    private String formToken;

    @Column(name = "card_token", length = 100)
    private String cardToken;

    @Column(name = "subscription_ref", length = 64)
    private String subscriptionRef;

    @Column(name = "customer_ref", length = 64)
    private String customerRef;

    @Column(name = "paid_until")
    private LocalDate paidUntil;

    @Column(name = "past_due_since")
    private LocalDate pastDueSince;

    @Column(name = "failed_order_ref", length = 64)
    private String failedOrderRef;

    @Column(name = "last_attempt_on")
    private LocalDate lastAttemptOn;

    @Column(name = "cancel_requested_at")
    private LocalDateTime cancelRequestedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    /** İptal istenmemiş ve abonelik hâlâ yürüyor mu? */
    public boolean isRunning() {
        return cancelRequestedAt == null
                && (status == CardSubscriptionStatus.SCHEDULED
                || status == CardSubscriptionStatus.ACTIVE
                || status == CardSubscriptionStatus.PAST_DUE);
    }

    /** Süre kendiliğinden uzayacak mı? Ödemesi alınamayan (PAST_DUE), iptal edilmiş ya da durmuş abonelikte hayır: orada süre gerçekten biter. */
    public boolean willRenew() {
        return isRunning() && status != CardSubscriptionStatus.PAST_DUE;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getBusinessId() { return businessId; }
    public void setBusinessId(Long businessId) { this.businessId = businessId; }
    public SubscriptionPlan getPlan() { return plan; }
    public void setPlan(SubscriptionPlan plan) { this.plan = plan; }
    public BillingPeriod getPeriod() { return period; }
    public void setPeriod(BillingPeriod period) { this.period = period; }
    public CardSubscriptionStatus getStatus() { return status; }
    public void setStatus(CardSubscriptionStatus status) { this.status = status; }
    public String getFormToken() { return formToken; }
    public void setFormToken(String formToken) { this.formToken = formToken; }
    public String getCardToken() { return cardToken; }
    public void setCardToken(String cardToken) { this.cardToken = cardToken; }
    public String getSubscriptionRef() { return subscriptionRef; }
    public void setSubscriptionRef(String subscriptionRef) { this.subscriptionRef = subscriptionRef; }
    public String getCustomerRef() { return customerRef; }
    public void setCustomerRef(String customerRef) { this.customerRef = customerRef; }
    public LocalDate getPaidUntil() { return paidUntil; }
    public void setPaidUntil(LocalDate paidUntil) { this.paidUntil = paidUntil; }
    public LocalDate getPastDueSince() { return pastDueSince; }
    public void setPastDueSince(LocalDate pastDueSince) { this.pastDueSince = pastDueSince; }
    public String getFailedOrderRef() { return failedOrderRef; }
    public void setFailedOrderRef(String failedOrderRef) { this.failedOrderRef = failedOrderRef; }
    public LocalDate getLastAttemptOn() { return lastAttemptOn; }
    public void setLastAttemptOn(LocalDate lastAttemptOn) { this.lastAttemptOn = lastAttemptOn; }
    public LocalDateTime getCancelRequestedAt() { return cancelRequestedAt; }
    public void setCancelRequestedAt(LocalDateTime cancelRequestedAt) { this.cancelRequestedAt = cancelRequestedAt; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
