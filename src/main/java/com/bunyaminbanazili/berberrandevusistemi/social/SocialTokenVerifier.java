package com.bunyaminbanazili.berberrandevusistemi.social;

import com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwsHeader;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.LocatorAdapter;
import org.springframework.stereotype.Component;

import java.security.Key;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Google / Apple kimlik jetonunu (ID token) doğrular: sağlayıcının imzası, yayıncı ({@code iss}),
 * hedef uygulama ({@code aud} bizim istemci kimliklerimizden biri), süre ({@code exp}) ve doğrulanmış e-posta.
 * Jetonu mobil uygulama sağlayıcının kendi giriş ekranından alır; sunucu yalnız doğrular.
 */
@Component
public class SocialTokenVerifier {

    private static final Set<String> GOOGLE_ISSUERS = Set.of("https://accounts.google.com", "accounts.google.com");
    private static final Set<String> APPLE_ISSUERS = Set.of("https://appleid.apple.com");

    private final JwksKeySource keys;
    private final SocialProperties props;

    public SocialTokenVerifier(JwksKeySource keys, SocialProperties props) {
        this.keys = keys;
        this.props = props;
    }

    public SocialIdentity verify(SocialProvider provider, String idToken) {
        String label = provider == SocialProvider.GOOGLE ? "Google" : "Apple";
        if (!props.enabled(provider)) {
            throw new BadRequestException(label + " ile giriş şu an kapalı");
        }
        Claims c;
        try {
            c = Jwts.parser()
                    .keyLocator(new LocatorAdapter<Key>() {
                        @Override
                        protected Key locate(JwsHeader header) {
                            return keys.key(provider, header.getKeyId()).orElse(null);
                        }
                    })
                    .clockSkewSeconds(60)
                    .build()
                    .parseSignedClaims(idToken)
                    .getPayload();
        } catch (JwtException | IllegalArgumentException e) {
            throw invalid(label);
        }

        Set<String> issuers = provider == SocialProvider.GOOGLE ? GOOGLE_ISSUERS : APPLE_ISSUERS;
        List<String> audiences = props.audiences(provider);
        Set<String> aud = c.getAudience();
        if (c.getIssuer() == null || !issuers.contains(c.getIssuer())
                || c.getExpiration() == null
                || aud == null || aud.stream().noneMatch(audiences::contains)
                || c.getSubject() == null || c.getSubject().isBlank()) {
            throw invalid(label);
        }

        String email = c.get("email", String.class);
        if (email == null || email.isBlank()) {
            throw new BadRequestException(label + " hesabınız e-posta paylaşmadı; e-postayla kaydolun");
        }
        // Google boolean, Apple bazen "true" metni gönderir
        Object verified = c.get("email_verified");
        if (!(Boolean.TRUE.equals(verified) || "true".equals(verified))) {
            throw new BadRequestException(label + " hesabınızın e-postası doğrulanmamış");
        }
        String name = c.get("name", String.class);
        return new SocialIdentity(provider, c.getSubject(), email.trim().toLowerCase(Locale.ROOT),
                name == null || name.isBlank() ? null : name.trim());
    }

    private static BadRequestException invalid(String label) {
        return new BadRequestException(label + " girişi doğrulanamadı; tekrar deneyin");
    }
}
