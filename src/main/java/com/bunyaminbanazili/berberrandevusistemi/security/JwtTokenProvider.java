package com.bunyaminbanazili.berberrandevusistemi.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.util.Date;
import java.util.Optional;
import java.util.UUID;

@Component
public class JwtTokenProvider {

    /** Token türü ayrımı: yenileme jetonu erişim jetonu olarak kullanılamaz. */
    private static final String TYPE_CLAIM = "typ";
    private static final String TYPE_ACCESS = "access";
    private static final String TYPE_REFRESH = "refresh";
    /** Yenileme jetonu aile kimliği talebi. */
    private static final String FAMILY_CLAIM = "fam";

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
        return build(user, expirationMs, TYPE_ACCESS, null, null);
    }

    /**
     * Yenileme jetonu: erişim jetonundan daha uzun ömürlüdür ve yalnız
     * {@code POST /api/auth/refresh} ucunda kabul edilir. {@code typ} talebi sayesinde
     * çalınmış bir yenileme jetonu korumalı uçlarda doğrudan kullanılamaz.
     */
    public String generateRefreshToken(CustomUserDetails user) {
        return generateRefreshToken(user, UUID.randomUUID().toString());
    }

    /**
     * Belirli bir aile kimliğiyle yenileme jetonu üretir (token zinciri devam ettirilirken kullanılır).
     */
    public String generateRefreshToken(CustomUserDetails user, String family) {
        String jti = UUID.randomUUID().toString();
        return build(user, refreshExpirationMs, TYPE_REFRESH, jti, family);
    }

    private String build(CustomUserDetails user, long ttlMs, String type, String jti, String family) {
        Date now = new Date();
        var builder = Jwts.builder()
                .subject(user.getUsername())
                .claim("role", user.getRole())
                .claim(TYPE_CLAIM, type)
                .issuedAt(now)
                .expiration(new Date(now.getTime() + ttlMs));
        if (jti != null) {
            builder.id(jti);
        }
        if (family != null) {
            builder.claim(FAMILY_CLAIM, family);
        }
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
     * Geçerliyse sahibini, verildiği anı ve staffId'yi döner — iptal kontrolü için {@code issuedAt}
     * gereklidir (şifre sıfırlama sonrası eski yenileme jetonları reddedilsin).
     */
    public Optional<TokenInfo> validateRefreshAndGetInfo(String token) {
        try {
            var claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
            if (!TYPE_REFRESH.equals(claims.get(TYPE_CLAIM, String.class))) return Optional.empty();
            if (claims.getSubject() == null) return Optional.empty();
            Date iat = claims.getIssuedAt();
            Long staffId = null;
            Object staffIdObj = claims.get("staffId");
            if (staffIdObj instanceof Number) {
                staffId = ((Number) staffIdObj).longValue();
            }
            return Optional.of(new TokenInfo(claims.getSubject(), iat == null ? null : iat.toInstant(), staffId));
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /** Doğrulanmış token içeriği. */
    public record TokenInfo(String username, java.time.Instant issuedAt, Long staffId) {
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

    /**
     * Token geçerliyse sahibini, verildiği anı ve staffId'yi döner; süresi dolmuş/bozuk ise boş döner.
     */
    public Optional<TokenInfo> parse(String token) {
        try {
            var claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
            // Yenileme jetonu erişim kapısından geçemez
            if (TYPE_REFRESH.equals(claims.get(TYPE_CLAIM, String.class))) return Optional.empty();
            if (claims.getSubject() == null) return Optional.empty();
            Date iat = claims.getIssuedAt();
            Long staffId = null;
            Object staffIdObj = claims.get("staffId");
            if (staffIdObj instanceof Number) {
                staffId = ((Number) staffIdObj).longValue();
            }
            return Optional.of(new TokenInfo(claims.getSubject(), iat == null ? null : iat.toInstant(), staffId));
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /**
     * Silinen hesabın jetonu, aynı e-posta ile açılan YENİ hesapta geçerli olmasın.
     * Yönetici hesaplarında staffId null olabilir; ikisi de null ise false döner (aynı hesap sayılır).
     * Filtre ve AuthService.refresh() birlikte kullanır.
     */
    public static boolean baskaHesabin(TokenInfo info, CustomUserDetails user) {
        return !java.util.Objects.equals(info.staffId(), user.getStaffId());
    }

    /**
     * Yenileme jetonundaki jti, family ve son kullanma anını döner.
     * İmza doğrulanır, typ refresh değilse veya jti/family boşsa boş döner (eski jetonlar reddedilir).
     */
    public Optional<RefreshClaims> refreshClaims(String token) {
        try {
            var claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
            if (!TYPE_REFRESH.equals(claims.get(TYPE_CLAIM, String.class))) return Optional.empty();
            String jti = claims.getId();
            String family = claims.get(FAMILY_CLAIM, String.class);
            if (jti == null || jti.isBlank() || family == null || family.isBlank()) return Optional.empty();
            java.time.Instant expiresAt = claims.getExpiration().toInstant();
            return Optional.of(new RefreshClaims(jti, family, expiresAt));
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /** Yenileme jetonu talepleri: jti, family, expiresAt. */
    public record RefreshClaims(String jti, String family, java.time.Instant expiresAt) {
    }
}
