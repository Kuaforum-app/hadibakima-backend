package com.bunyaminbanazili.berberrandevusistemi.request;

import com.bunyaminbanazili.berberrandevusistemi.enums.BusinessAudience;
import jakarta.validation.constraints.Pattern;
import com.bunyaminbanazili.berberrandevusistemi.enums.BusinessCategory;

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
        @NotBlank(message = "Telefon boş bırakılamaz") @Size(max = 20, message = "Telefon en fazla 20 karakter olabilir") @Pattern(regexp = "^[0-9 +()-]*$", message = "Telefon yalnız rakam, boşluk ve + ( ) - içerebilir") String phoneNumber,
        /** İşletme türü ve kitlesi (web listesi filtreleri). Eski uygulama sürümleri göndermez: boş kalabilir. */
        BusinessCategory category,
        BusinessAudience audience
) {
}
