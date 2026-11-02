package com.bunyaminbanazili.berberrandevusistemi.response;

import java.time.LocalDateTime;

/** Sahibin gördüğü davet: code tiresiz, displayCode paylaşırken okunaklı (K7M-42P). link: PWA'daki davet sayfası. */
public record InviteResponse(Long id, String code, String displayCode, String fullName, String link,
                             LocalDateTime createdAt, LocalDateTime expiresAt) {
}
