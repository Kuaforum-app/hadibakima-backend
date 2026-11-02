package com.bunyaminbanazili.berberrandevusistemi.request;

import com.bunyaminbanazili.berberrandevusistemi.validation.StrongPassword;
import jakarta.validation.constraints.NotBlank;

public record ChangePasswordRequest(
        @NotBlank(message = "Mevcut şifre boş bırakılamaz") String oldPassword,
        @NotBlank(message = "Yeni şifre boş bırakılamaz") @StrongPassword String newPassword
) {
}
