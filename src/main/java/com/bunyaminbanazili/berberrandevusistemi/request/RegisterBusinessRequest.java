package com.bunyaminbanazili.berberrandevusistemi.request;

import com.bunyaminbanazili.berberrandevusistemi.validation.StrongPassword;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Mobil uygulamadaki "İşletme hesabıyla kaydol" formu. */
public record RegisterBusinessRequest(
        @NotBlank(message = "İşletme adı boş bırakılamaz") @Size(min = 2, max = 80) String businessName,
        @NotBlank(message = "Ad soyad boş bırakılamaz") @Size(max = 80) String fullName,
        @NotBlank(message = "E-posta boş bırakılamaz") @Email(message = "Geçerli bir e-posta giriniz") String email,
        @NotBlank(message = "Şifre boş bırakılamaz") @StrongPassword String password,
        @NotBlank(message = "Telefon boş bırakılamaz") String phoneNumber
) {
}
