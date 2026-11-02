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

    private final SecretKey key;
    private final long expirationMs;

    public JwtTokenProvider(@Value("${jwt.secret}") String secret,
                            @Value("${jwt.expiration}") long expirationMs) {
        this.key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(secret));
        this.expirationMs = expirationMs;
    }

    public String generateToken(CustomUserDetails user) {
        Date now = new Date();
        var builder = Jwts.builder()
                .subject(user.getUsername())
                .claim("role", user.getRole())
                .issuedAt(now)
                .expiration(new Date(now.getTime() + expirationMs));
        if (user.getStaffId() != null) builder.claim("staffId", user.getStaffId());
        if (user.getBusinessId() != null) builder.claim("businessId", user.getBusinessId());
        return builder.signWith(key).compact();
    }

    public long getExpirationMs() {
        return expirationMs;
    }

    /** Doğrulanmış token içeriği. */
    public record TokenInfo(String username, java.time.Instant issuedAt) {
    }

    /** Token geçerliyse sahibini ve verildiği anı döner; süresi dolmuş/bozuk ise boş döner. */
    public Optional<TokenInfo> parse(String token) {
        try {
            var claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
            if (claims.getSubject() == null) return Optional.empty();
            Date iat = claims.getIssuedAt();
            return Optional.of(new TokenInfo(claims.getSubject(), iat == null ? null : iat.toInstant()));
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /** Token geçerliyse e-postayı döner; süresi dolmuş/bozuk ise boş döner (istisna fırlatmaz). */
    public Optional<String> validateAndGetUsername(String token) {
        try {
            return Optional.ofNullable(Jwts.parser().verifyWith(key).build()
                    .parseSignedClaims(token).getPayload().getSubject());
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
