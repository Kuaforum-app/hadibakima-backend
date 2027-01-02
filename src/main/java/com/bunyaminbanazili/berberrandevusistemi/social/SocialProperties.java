package com.bunyaminbanazili.berberrandevusistemi.social;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * Google / Apple ile giriş ayarları. Kimlik jetonunun {@code aud} değeri bu listelerden biri olmalıdır.
 * Liste boşsa o sağlayıcı kapalıdır.
 *
 * @param googleClientIds Google Cloud'daki OAuth istemci kimlikleri (Android, iOS, web; virgülle)
 * @param appleAudiences  Apple'da uygulamanın paket kimliği (bundle id) ve varsa Services ID (virgülle)
 * @param appleTeamId     Apple Developer Team ID (örn. BUPNRR9N93) — hesap silmede jeton iptali için
 * @param appleKeyId      Apple Sign in with Apple özel anahtarının Key ID'si
 * @param applePrivateKey Apple .p8 özel anahtarı (PEM veya \n kaçışlı tek satır)
 * @param appleTokenUrl   Apple /auth/token adresi (testlerde yerel adrese yönlendirilebilir)
 * @param appleRevokeUrl  Apple /auth/revoke adresi (testlerde yerel adrese yönlendirilebilir)
 */
@ConfigurationProperties(prefix = "app.social")
public record SocialProperties(
        List<String> googleClientIds,
        List<String> appleAudiences,
        String appleTeamId,
        String appleKeyId,
        String applePrivateKey,
        String appleTokenUrl,
        String appleRevokeUrl
) {

    public static final String DEFAULT_APPLE_TOKEN_URL = "https://appleid.apple.com/auth/token";
    public static final String DEFAULT_APPLE_REVOKE_URL = "https://appleid.apple.com/auth/revoke";

    public static SocialProperties of(List<String> googleClientIds, List<String> appleAudiences) {
        return new SocialProperties(googleClientIds, appleAudiences, null, null, null, null, null);
    }

    public List<String> audiences(SocialProvider p) {
        List<String> l = p == SocialProvider.GOOGLE ? googleClientIds : appleAudiences;
        return l == null ? List.of() : l.stream().map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    public boolean enabled(SocialProvider p) {
        return !audiences(p).isEmpty();
    }

    public String appleClientId() {
        List<String> list = audiences(SocialProvider.APPLE);
        return list.isEmpty() ? null : list.get(0);
    }

    public boolean appleRevocationConfigured() {
        return appleClientId() != null
                && notBlank(appleTeamId)
                && notBlank(appleKeyId)
                && notBlank(applePrivateKey);
    }

    public String effectiveAppleTokenUrl() {
        return notBlank(appleTokenUrl) ? appleTokenUrl.trim() : DEFAULT_APPLE_TOKEN_URL;
    }

    public String effectiveAppleRevokeUrl() {
        return notBlank(appleRevokeUrl) ? appleRevokeUrl.trim() : DEFAULT_APPLE_REVOKE_URL;
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
