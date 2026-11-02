package com.bunyaminbanazili.berberrandevusistemi.request;

import com.bunyaminbanazili.berberrandevusistemi.validation.StrongPassword;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

/** İşletme sahibinin yeni çalışan eklemesi. serviceIds boşsa tüm aktif hizmetler atanır. */
public record CreateStaffRequest(
        @NotBlank(message = "Ad soyad boş bırakılamaz") @Size(max = 80) String fullName,
        @NotBlank(message = "E-posta boş bırakılamaz") @Email(message = "Geçerli bir e-posta giriniz") String email,
        @NotBlank(message = "Şifre boş bırakılamaz") @StrongPassword String password,
        String phoneNumber,
        @Size(max = 80) String title,
        List<Long> serviceIds
) {
}
