package com.bunyaminbanazili.berberrandevusistemi.request;

import jakarta.validation.constraints.NotBlank;

/**
 * Yönetici işletme silme onayı: slug'un aynen yazılması gerekir.
 */
public record DeleteBusinessRequest(@NotBlank String confirmSlug) {
}
