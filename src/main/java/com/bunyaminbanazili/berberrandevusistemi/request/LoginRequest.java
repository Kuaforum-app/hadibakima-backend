package com.bunyaminbanazili.berberrandevusistemi.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(
        @NotBlank(message = "E-posta boş bırakılamaz") String email,
        @NotBlank(message = "Şifre boş bırakılamaz") String password,
        @Size(max = 10) String totpCode
) {
    public LoginRequest(String email, String password) {
        this(email, password, null);
    }
}
