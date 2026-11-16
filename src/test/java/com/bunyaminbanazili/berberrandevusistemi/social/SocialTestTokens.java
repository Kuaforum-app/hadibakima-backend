package com.bunyaminbanazili.berberrandevusistemi.social;

import io.jsonwebtoken.Jwts;

import java.security.KeyPair;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;

/** Testler için sahte Google / Apple kimlik jetonu üretir (yerel RSA anahtarıyla, kid = "k1"). */
public final class SocialTestTokens {

    public static final String GOOGLE_AUD = "test-google-client.apps.googleusercontent.com";
    public static final String APPLE_AUD = "com.hadibakima.test";
    public static final KeyPair KEYS = Jwts.SIG.RS256.keyPair().build();
    public static final KeyPair OTHER_KEYS = Jwts.SIG.RS256.keyPair().build();

    private SocialTestTokens() {
    }

    /** "k1" kimliğine yalnız {@link #KEYS} açık anahtarını veren kaynak. */
    public static JwksKeySource keySource() {
        return (provider, kid) -> "k1".equals(kid) ? Optional.of((PublicKey) KEYS.getPublic()) : Optional.empty();
    }

    public static String google(String sub, String email) {
        return token("https://accounts.google.com", GOOGLE_AUD, sub, email, true, Instant.now().plusSeconds(600), KEYS.getPrivate());
    }

    public static String apple(String sub, String email) {
        return token("https://appleid.apple.com", APPLE_AUD, sub, email, "true", Instant.now().plusSeconds(600), KEYS.getPrivate());
    }

    public static String token(String iss, String aud, String sub, String email, Object emailVerified,
                               Instant exp, PrivateKey key) {
        var b = Jwts.builder().header().keyId("k1").and()
                .issuer(iss).audience().add(aud).and().subject(sub)
                .issuedAt(new Date()).expiration(Date.from(exp));
        if (email != null) b.claim("email", email);
        if (emailVerified != null) b.claim("email_verified", emailVerified);
        return b.signWith(key, Jwts.SIG.RS256).compact();
    }
}
