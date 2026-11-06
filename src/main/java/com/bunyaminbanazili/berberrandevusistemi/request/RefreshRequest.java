package com.bunyaminbanazili.berberrandevusistemi.request;

import jakarta.validation.constraints.NotBlank;

/** Erişim jetonu yenileme isteği: giriş cevabında verilen yenileme jetonu gönderilir. */
public record RefreshRequest(
        @NotBlank String refreshToken
) {
}
