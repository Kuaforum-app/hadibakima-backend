package com.bunyaminbanazili.berberrandevusistemi.social;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * Google / Apple ile giriş ayarları. Kimlik jetonunun {@code aud} değeri bu listelerden biri olmalıdır.
 * Liste boşsa o sağlayıcı kapalıdır.
 *
 * @param googleClientIds Google Cloud'daki OAuth istemci kimlikleri (Android, iOS, web; virgülle)
 * @param appleAudiences  Apple'da uygulamanın paket kimliği (bundle id) ve varsa Services ID (virgülle)
 */
@ConfigurationProperties(prefix = "app.social")
public record SocialProperties(List<String> googleClientIds, List<String> appleAudiences) {

    public List<String> audiences(SocialProvider p) {
        List<String> l = p == SocialProvider.GOOGLE ? googleClientIds : appleAudiences;
        return l == null ? List.of() : l.stream().map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    public boolean enabled(SocialProvider p) {
        return !audiences(p).isEmpty();
    }
}
