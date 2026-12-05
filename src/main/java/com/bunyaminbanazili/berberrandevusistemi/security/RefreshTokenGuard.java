package com.bunyaminbanazili.berberrandevusistemi.security;

import com.bunyaminbanazili.berberrandevusistemi.entity.UsedRefreshToken;
import com.bunyaminbanazili.berberrandevusistemi.repository.UsedRefreshTokenRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

@Service
public class RefreshTokenGuard {

    private final UsedRefreshTokenRepository repo;
    private final Clock clock;

    public static final long GRACE_SECONDS = 60;

    public RefreshTokenGuard(UsedRefreshTokenRepository repo, Clock clock) {
        this.repo = repo;
        this.clock = clock;
    }

    public enum Result {
        OK, GRACE, REUSED, REVOKED
    }

    /**
     * Jetonu tüketir: jti daha önce kullanılmışsa ve 60 saniye tolerans süresi dolmamışsa GRACE döner (aile iptal edilmez),
     * tolerans süresi dolmuşsa aile iptal edilir (REUSED),
     * aile zaten iptal edildiyse REVOKED, aksi halde kaydedilir (OK).
     * REQUIRES_NEW ile çağrıyı yapan işlem geri alınırsa bile iptal kalıcı olur.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Result consume(String jti, String family, Instant expiresAt) {
        if (repo.existsByFamilyAndRevokedTrue(family)) {
            return Result.REVOKED;
        }
        if (repo.existsById(jti)) {
            UsedRefreshToken existing = repo.findById(jti).orElse(null);
            if (existing != null && !existing.isRevoked() && existing.getUsedAt() != null) {
                LocalDateTime nowUtc = LocalDateTime.now(clock.withZone(ZoneOffset.UTC));
                if (nowUtc.isBefore(existing.getUsedAt().plusSeconds(GRACE_SECONDS))) {
                    return Result.GRACE;
                }
            }
            repo.revokeFamily(family);
            return Result.REUSED;
        }
        LocalDateTime nowUtc = LocalDateTime.now(clock.withZone(ZoneOffset.UTC));
        repo.saveAndFlush(new UsedRefreshToken(jti, family, utc(expiresAt), false, nowUtc));
        return Result.OK;
    }

    /**
     * Bu cihazın zincirini sonlandırır: jti kaydedilir (yoksa) ve aile iptal edilir.
     * REQUIRES_NEW ile çağrıyı yapan işlem geri alınırsa bile iptal kalıcı olur.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void revoke(String jti, String family, Instant expiresAt) {
        if (!repo.existsById(jti)) {
            repo.saveAndFlush(new UsedRefreshToken(jti, family, utc(expiresAt), true));
        }
        repo.revokeFamily(family);
    }

    /** Her gece 03:40 (Europe/Istanbul) süresi dolmuş kayıtları temizler. */
    @Scheduled(cron = "0 40 3 * * *", zone = "Europe/Istanbul")
    @Transactional
    public void cleanup() {
        LocalDateTime nowUtc = LocalDateTime.now(clock.withZone(ZoneOffset.UTC));
        repo.deleteExpired(nowUtc);
    }

    private static LocalDateTime utc(Instant i) {
        return LocalDateTime.ofInstant(i, ZoneOffset.UTC);
    }
}
