package com.bunyaminbanazili.berberrandevusistemi.request;

import com.bunyaminbanazili.berberrandevusistemi.enums.BusinessAudience;
import com.bunyaminbanazili.berberrandevusistemi.enums.BusinessCategory;

import com.bunyaminbanazili.berberrandevusistemi.social.SocialProvider;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Google / Apple ile "İşletme hesabıyla kaydol". E-posta ve şifre sorulmaz: e-posta sağlayıcının
 * doğruladığı adrestir, şifre yoktur (istenirse "Şifremi unuttum" ile sonradan belirlenir).
 */
public record SocialRegisterRequest(
        @NotNull(message = "Sağlayıcı seçilmedi") SocialProvider provider,
        @NotBlank(message = "Kimlik jetonu boş") @Size(max = 8192) String idToken,
        @NotBlank(message = "İşletme adı boş bırakılamaz") @Size(min = 2, max = 80) String businessName,
        @NotBlank(message = "Ad soyad boş bırakılamaz") @Size(max = 80) String fullName,
        @NotBlank(message = "Telefon boş bırakılamaz") String phoneNumber,
        BusinessCategory category,
        BusinessAudience audience,
        @Size(max = 2048) String authorizationCode
) {
    public SocialRegisterRequest(SocialProvider provider, String idToken, String businessName, String fullName,
                                 String phoneNumber, BusinessCategory category, BusinessAudience audience) {
        this(provider, idToken, businessName, fullName, phoneNumber, category, audience, null);
    }
}
