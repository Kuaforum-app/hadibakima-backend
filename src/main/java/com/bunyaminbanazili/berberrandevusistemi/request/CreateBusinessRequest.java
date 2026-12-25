package com.bunyaminbanazili.berberrandevusistemi.request;

import com.bunyaminbanazili.berberrandevusistemi.enums.SubscriptionPlan;
import com.bunyaminbanazili.berberrandevusistemi.validation.StrongPassword;
import jakarta.validation.constraints.*;

/** Platform yöneticisinin abonelik satıldığında yeni işletme + sahip hesabı açması. */
public record CreateBusinessRequest(
        @NotBlank(message = "İşletme adı boş bırakılamaz") @Size(max = 80) String businessName,
        /** Boşsa işletme adından üretilir. */
        @Pattern(regexp = "^[a-z0-9]+(-[a-z0-9]+)*$", message = "Kısa ad sadece küçük harf, rakam ve tire içerebilir")
        String slug,
        @NotBlank(message = "Sahip adı boş bırakılamaz") String ownerFullName,
        @NotBlank @Email(message = "Geçerli bir e-posta giriniz") String ownerEmail,
        @NotBlank(message = "Şifre boş bırakılamaz") @StrongPassword String ownerPassword,
        String ownerPhone,
        /** Boşsa 1 yıl. */
        @Min(1) @Max(10) Integer subscriptionYears,
        /** Boşsa PRO kalır. */
        SubscriptionPlan plan,
        /** Doğruysa ücretsiz denemeyle açılır; subscriptionYears yok sayılır. */
        Boolean trial
) {
}
