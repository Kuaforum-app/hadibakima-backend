package com.bunyaminbanazili.berberrandevusistemi.request;

import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

public record UseSessionRequest(
        LocalDateTime usedAt,
        Long appointmentId,
        @Size(max = 300, message = "Not en fazla 300 karakter olabilir")
        String note
) {
}
