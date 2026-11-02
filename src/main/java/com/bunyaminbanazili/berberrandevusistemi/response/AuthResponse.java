package com.bunyaminbanazili.berberrandevusistemi.response;

import java.time.LocalDate;

/**
 * Giriş cevabı. Flutter role'e göre ekran açar:
 * ADMIN -> yönetim paneli, OWNER -> işletme + kendi takvimi, STAFF -> kendi takvimi.
 */
public record AuthResponse(
        String accessToken,
        String tokenType,
        long expiresInMs,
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
        Boolean businessPublished
) {
}
