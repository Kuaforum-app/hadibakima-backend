package com.bunyaminbanazili.berberrandevusistemi.security;

import com.bunyaminbanazili.berberrandevusistemi.entity.UsedRefreshToken;
import com.bunyaminbanazili.berberrandevusistemi.repository.UsedRefreshTokenRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@TestPropertySource(locations = "classpath:application.properties", properties = "app.email-verification-required=false")
class RefreshTokenGuardTest {

    @Autowired
    RefreshTokenGuard guard;

    @Autowired
    UsedRefreshTokenRepository repo;

    @Autowired
    JwtTokenProvider jwt;

    @Test
    @Transactional
    void consume_firstTimeOk_secondTimeGrace_familyNotRevoked() {
        String family = UUID.randomUUID().toString();
        String jti1 = UUID.randomUUID().toString();
        String jti2 = UUID.randomUUID().toString();
        Instant exp = Instant.now().plusSeconds(3600);

        // İlk tüketim OK
        assertThat(guard.consume(jti1, family, exp)).isEqualTo(RefreshTokenGuard.Result.OK);
        // Aynı jti tekrar GRACE (60 sn tolerans)
        assertThat(guard.consume(jti1, family, exp)).isEqualTo(RefreshTokenGuard.Result.GRACE);
        // Aynı aileye ait yeni jti OK (aile iptal edilmedi)
        assertThat(guard.consume(jti2, family, exp)).isEqualTo(RefreshTokenGuard.Result.OK);
    }

    @Test
    void consume_afterGracePeriod_reusedAndFamilyRevoked() {
        String family = UUID.randomUUID().toString();
        String jti1 = UUID.randomUUID().toString();
        String jti2 = UUID.randomUUID().toString();
        Instant exp = Instant.now().plusSeconds(3600);

        // 61 saniye önce kullanılmış gibi kaydet
        LocalDateTime usedAt = LocalDateTime.now(ZoneOffset.UTC).minusSeconds(61);
        repo.saveAndFlush(new UsedRefreshToken(jti1, family, LocalDateTime.ofInstant(exp, ZoneOffset.UTC), false, usedAt));

        // 61 saniye sonra tekrar gelirse REUSED ve aile iptal
        assertThat(guard.consume(jti1, family, exp)).isEqualTo(RefreshTokenGuard.Result.REUSED);
        // Aynı aileye ait yeni jti REVOKED
        assertThat(guard.consume(jti2, family, exp)).isEqualTo(RefreshTokenGuard.Result.REVOKED);
    }

    @Test
    @Transactional
    void revoke_revokesFamily_otherFamilyOk() {
        String family1 = UUID.randomUUID().toString();
        String family2 = UUID.randomUUID().toString();
        String jti1 = UUID.randomUUID().toString();
        String jti2 = UUID.randomUUID().toString();
        String jti3 = UUID.randomUUID().toString();
        Instant exp = Instant.now().plusSeconds(3600);

        // family1 için bir tüketim
        guard.consume(jti1, family1, exp);
        // family1 iptal
        guard.revoke(jti1, family1, exp);
        // family1'e ait yeni jti REVOKED
        assertThat(guard.consume(jti2, family1, exp)).isEqualTo(RefreshTokenGuard.Result.REVOKED);
        // Farklı aile OK
        assertThat(guard.consume(jti3, family2, exp)).isEqualTo(RefreshTokenGuard.Result.OK);
    }

    @Test
    @Transactional
    void cleanup_deletesExpiredKeepsFuture() {
        String familyPast = UUID.randomUUID().toString();
        String familyFuture = UUID.randomUUID().toString();
        String jtiPast = UUID.randomUUID().toString();
        String jtiFuture = UUID.randomUUID().toString();

        // Geçmişte süresi dolmuş
        Instant pastExp = Instant.now().minusSeconds(3600);
        guard.consume(jtiPast, familyPast, pastExp);
        // Gelecekte süresi dolacak
        Instant futureExp = Instant.now().plusSeconds(3600);
        guard.consume(jtiFuture, familyFuture, futureExp);

        // Temizleme çalıştır
        guard.cleanup();

        // Geçmişteki silinmiş
        assertThat(repo.existsById(jtiPast)).isFalse();
        // Gelecekteki duruyor
        assertThat(repo.existsById(jtiFuture)).isTrue();
    }

    @Test
    void jwtTokenProvider_refreshClaims_works() {
        CustomUserDetails user = new CustomUserDetails(5L, 2L, "a@b.com", "x", "OWNER", true);

        // Aile belirtilmiş yenileme jetonu
        String tokenWithFamily = jwt.generateRefreshToken(user, "aile-1");
        var claimsOpt = jwt.refreshClaims(tokenWithFamily);
        assertThat(claimsOpt).isPresent();
        assertThat(claimsOpt.get().family()).isEqualTo("aile-1");
        assertThat(claimsOpt.get().jti()).isNotBlank();

        // İki ayrı generateRefreshToken(user) farklı family üretir
        String token1 = jwt.generateRefreshToken(user);
        String token2 = jwt.generateRefreshToken(user);
        var c1 = jwt.refreshClaims(token1);
        var c2 = jwt.refreshClaims(token2);
        assertThat(c1).isPresent();
        assertThat(c2).isPresent();
        assertThat(c1.get().family()).isNotEqualTo(c2.get().family());

        // Erişim jetonu için refreshClaims boş
        String accessToken = jwt.generateToken(user);
        assertThat(jwt.refreshClaims(accessToken)).isEmpty();
    }
}
