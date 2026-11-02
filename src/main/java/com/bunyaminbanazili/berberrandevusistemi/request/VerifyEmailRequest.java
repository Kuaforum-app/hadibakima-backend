package com.bunyaminbanazili.berberrandevusistemi.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record VerifyEmailRequest(
        @NotBlank(message = "Kod boş bırakılamaz") @Pattern(regexp = "\\s*\\d{6}\\s*", message = "Kod 6 haneli olmalı") String code
) {
}
