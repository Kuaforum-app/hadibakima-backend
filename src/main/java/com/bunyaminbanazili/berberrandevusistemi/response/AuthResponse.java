package com.bunyaminbanazili.berberrandevusistemi.response;

import java.time.LocalDate;

/**
 * Giriş cevabı. Flutter role'e göre ekran açar:
 * ADMIN -> yönetim paneli, OWNER -> işletme + kendi takvimi, STAFF -> kendi takvimi.
 */
public record AuthResponse(
        String accessToken,
        /** Erişim jetonu süresi dolunca POST /api/auth/refresh ile yenilenir (daha uzun ömürlü). */
        String refreshToken,
        String tokenType,
        long expiresInMs,
        long refreshExpiresInMs,
        String role,
        Long staffId,
        Long businessId,
        String fullName,
        String businessName,
        String businessSlug,
        LocalDate subscriptionEndsAt,
        boolean subscriptionActive,
        boolean trial,
        /** E-posta doğrulandı mı. Uygulamadan kaydolan sahip doğrulayana kadar işletme sayfası müşteriye kapalıdır. */
        boolean emailVerified,
        /** İşletme sayfası müşterilere açık mı (yönetici için null). */
        Boolean businessPublished,
        /** İşletme kurulumu tamamlandı mı (adres dolu ve en az bir aktif hizmet var). Yönetici için null. */
        Boolean setupCompleted,
        /** Profil tamamlama kartını sahip kapattı mı (yönetici için false). */
        boolean profileHintDismissed,
        /** Kart aboneliği yürüyor ve süre kendiliğinden uzayacak mı; true iken uygulama 'N gün kaldı' yazmaz. Yönetici için false. */
        boolean autoRenew
) {
}
