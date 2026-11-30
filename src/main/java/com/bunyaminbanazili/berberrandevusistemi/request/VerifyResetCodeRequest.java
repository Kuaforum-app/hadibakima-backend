package com.bunyaminbanazili.berberrandevusistemi.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record VerifyResetCodeRequest(
        @NotBlank(message = "E-posta boş bırakılamaz") @Email(message = "Geçerli bir e-posta giriniz") String email,
        @NotBlank(message = "Kod boş bırakılamaz") @Pattern(regexp = "\\s*\\d{6}\\s*", message = "Kod 6 haneli olmalı") String code
) {
}
