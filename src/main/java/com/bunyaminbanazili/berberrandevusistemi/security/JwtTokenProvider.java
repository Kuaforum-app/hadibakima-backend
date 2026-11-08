package com.bunyaminbanazili.berberrandevusistemi.security;

import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.util.Date;
import java.util.Optional;

@Component
public class JwtTokenProvider {

    /** Token türü ayrımı: yenileme jetonu erişim jetonu olarak kullanılamaz. */
    private static final String TYPE_CLAIM = "typ";
    private static final String TYPE_ACCESS = "access";
    private static final String TYPE_REFRESH = "refresh";

    private final SecretKey key;
    private final long expirationMs;
    private final long refreshExpirationMs;

    public JwtTokenProvider(@Value("${jwt.secret}") String secret,
                            @Value("${jwt.expiration}") long expirationMs,
                            @Value("${jwt.refresh-expiration:7776000000}") long refreshExpirationMs) {
        this.key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(secret));
        this.expirationMs = expirationMs;
        this.refreshExpirationMs = refreshExpirationMs;
    }

    public String generateToken(CustomUserDetails user) {
        return build(user, expirationMs, TYPE_ACCESS);
    }

    /**
     * Yenileme jetonu: erişim jetonundan daha uzun ömürlüdür ve yalnız
     * {@code POST /api/auth/refresh} ucunda kabul edilir. {@code typ} talebi sayesinde
     * çalınmış bir yenileme jetonu korumalı uçlarda doğrudan kullanılamaz.
     */
    public String generateRefreshToken(CustomUserDetails user) {
        return build(user, refreshExpirationMs, TYPE_REFRESH);
    }

    private String build(CustomUserDetails user, long ttlMs, String type) {
        Date now = new Date();
        var builder = Jwts.builder()
                .subject(user.getUsername())
                .claim("role", user.getRole())
                .claim(TYPE_CLAIM, type)
                .issuedAt(now)
                .expiration(new Date(now.getTime() + ttlMs));
        if (user.getStaffId() != null) builder.claim("staffId", user.getStaffId());
        if (user.getBusinessId() != null) builder.claim("businessId", user.getBusinessId());
        return builder.signWith(key).compact();
    }

    public long getExpirationMs() {
        return expirationMs;
    }

    public long getRefreshExpirationMs() {
        return refreshExpirationMs;
    }

    /**
     * Yalnız yenileme jetonunu kabul eder; erişim jetonu verilirse boş döner.
     * Böylece erişim jetonuyla süresiz yenileme zinciri kurulamaz.
     */
    public Optional<String> validateRefreshAndGetUsername(String token) {
        return validateRefreshAndGetInfo(token).map(TokenInfo::username);
    }

    /**
     * Yalnız yenileme jetonunu kabul eder; erişim jetonu verilirse boş döner.
     * Geçerliyse sahibini ve verildiği anı döner — iptal kontrolü için {@code issuedAt}
     * gereklidir (şifre sıfırlama sonrası eski yenileme jetonları reddedilsin).
     */
    public Optional<TokenInfo> validateRefreshAndGetInfo(String token) {
        try {
            var claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
            if (!TYPE_REFRESH.equals(claims.get(TYPE_CLAIM, String.class))) return Optional.empty();
            if (claims.getSubject() == null) return Optional.empty();
            Date iat = claims.getIssuedAt();
            return Optional.of(new TokenInfo(claims.getSubject(), iat == null ? null : iat.toInstant()));
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /** Doğrulanmış token içeriği. */
    public record TokenInfo(String username, java.time.Instant issuedAt) {
    }

    /**
     * Token iptal edilmiş mi? Şifre sıfırlama gibi işlemlerden sonra kullanıcıya bir
     * {@code tokensValidAfter} sınırı yazılır; bu sınırdan önce üretilmiş token'lar geçersizdir.
     * {@code iat} saniye hassasiyetindedir; bu yüzden karşılaştırma epoch saniyesiyle yapılır.
     * <p>Kural tek yerde tutulur: hem {@link JwtAuthenticationFilter} hem de
     * {@code AuthService.refresh()} bu yardımcıyı çağırır.</p>
     */
    public static boolean iptalEdilmis(java.time.Instant verilisZamani, java.time.Instant gecerlilikBaslangici) {
        if (gecerlilikBaslangici == null) return false;
        if (verilisZamani == null) return true;
        return verilisZamani.getEpochSecond() < gecerlilikBaslangici.getEpochSecond();
    }

    /** Token geçerliyse sahibini ve verildiği anı döner; süresi dolmuş/bozuk ise boş döner. */
    public Optional<TokenInfo> parse(String token) {
        try {
            var claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
            // Yenileme jetonu erişim kapısından geçemez
            if (TYPE_REFRESH.equals(claims.get(TYPE_CLAIM, String.class))) return Optional.empty();
            if (claims.getSubject() == null) return Optional.empty();
            Date iat = claims.getIssuedAt();
            return Optional.of(new TokenInfo(claims.getSubject(), iat == null ? null : iat.toInstant()));
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /**
     * Token geçerliyse e-postayı döner; süresi dolmuş/bozuk ise boş döner (istisna fırlatmaz).
     * <p><b>Yenileme jetonu ({@code typ=refresh}) burada REDDEDİLİR:</b> aksi halde 90 gün
     * ömürlü bir yenileme jetonu 30 günlük erişim jetonu yerine korumalı uçlarda kullanılabilir,
     * yani erişim jetonunun kısa ömrü anlamsızlaşırdı.
     */
    public Optional<String> validateAndGetUsername(String token) {
        try {
            var claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
            if (TYPE_REFRESH.equals(claims.get(TYPE_CLAIM, String.class))) return Optional.empty();
            return Optional.ofNullable(claims.getSubject());
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
