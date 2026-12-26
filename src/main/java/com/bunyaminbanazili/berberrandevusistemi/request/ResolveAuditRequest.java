package com.bunyaminbanazili.berberrandevusistemi.request;

import jakarta.validation.constraints.NotNull;

public record ResolveAuditRequest(
        @NotNull(message = "Durum seçilmedi") Boolean resolved
) {
}
