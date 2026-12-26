package com.bunyaminbanazili.berberrandevusistemi.response;

import java.time.LocalDate;

/**
 * Yönetim paneli için işletmenin kart aboneliği durumu.
 * status: SCHEDULED (kart alındı, süre bitince çekilecek), ACTIVE, PAST_DUE (ödeme alınamadı,
 * graceEndsOn gününe kadar açık), CANCELED (iptal edildi, işletme subscriptionEndsAt'e kadar açık),
 * STOPPED (ödeme alınamadığı için kart aboneliği bitti).
 */
public record AdminCardResponse(String status, LocalDate nextChargeOn, LocalDate graceEndsOn) {
}
