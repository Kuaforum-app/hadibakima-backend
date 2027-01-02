package com.bunyaminbanazili.berberrandevusistemi.request;

import com.bunyaminbanazili.berberrandevusistemi.social.SocialProvider;
import jakarta.validation.constraints.Size;

/** Hesap silme onayı: mevcut şifre YA DA Google/Apple ile kaydolan hesapta sağlayıcıdan yeni alınan kimlik jetonu. */
public record DeleteAccountRequest(
        @Size(max = 200) String password,
        SocialProvider provider,
        @Size(max = 8192) String idToken,
        @Size(max = 2048) String authorizationCode
) {
    public DeleteAccountRequest(String password, SocialProvider provider, String idToken) {
        this(password, provider, idToken, null);
    }
}
