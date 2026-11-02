package com.bunyaminbanazili.berberrandevusistemi.request;

import com.bunyaminbanazili.berberrandevusistemi.validation.StrongPassword;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Berber davet koduyla kendi hesabını açar. */
public record JoinWithInviteRequest(
        @NotBlank(message = "Davet kodu boş bırakılamaz") String code,
        @NotBlank(message = "Ad soyad boş bırakılamaz") @Size(min = 2, max = 80) String fullName,
        @NotBlank(message = "E-posta boş bırakılamaz") @Email(message = "Geçerli bir e-posta giriniz") String email,
        @NotBlank(message = "Şifre boş bırakılamaz") @StrongPassword String password,
        String phoneNumber
) {
}
