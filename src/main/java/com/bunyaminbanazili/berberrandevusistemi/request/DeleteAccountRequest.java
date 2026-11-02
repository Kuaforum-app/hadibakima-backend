package com.bunyaminbanazili.berberrandevusistemi.request;

import jakarta.validation.constraints.NotBlank;

/** Hesap silme onayı: mevcut şifre. */
public record DeleteAccountRequest(@NotBlank(message = "Şifreni yaz") String password) {
}
