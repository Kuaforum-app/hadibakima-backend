package com.bunyaminbanazili.berberrandevusistemi.response;

/**
 * Kart formu yanıtı. content: iyzico'nun kart formu betiği.
 */
public record CardCheckoutResponse(String token, String content, boolean chargesNow) {
}
