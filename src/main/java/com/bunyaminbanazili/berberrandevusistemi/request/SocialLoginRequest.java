package com.bunyaminbanazili.berberrandevusistemi.request;

import com.bunyaminbanazili.berberrandevusistemi.social.SocialProvider;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Google / Apple ile giriş: mobil uygulamanın sağlayıcıdan aldığı kimlik jetonu. */
public record SocialLoginRequest(
        @NotNull(message = "Sağlayıcı seçilmedi") SocialProvider provider,
        @NotBlank(message = "Kimlik jetonu boş") @Size(max = 8192) String idToken
) {
}
