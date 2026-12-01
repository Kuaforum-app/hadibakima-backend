package com.bunyaminbanazili.berberrandevusistemi.repository;

import com.bunyaminbanazili.berberrandevusistemi.entity.UsedRefreshToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;

public interface UsedRefreshTokenRepository extends JpaRepository<UsedRefreshToken, String> {

    boolean existsByFamilyAndRevokedTrue(String family);

    @Modifying
    @Query("update UsedRefreshToken t set t.revoked = true where t.family = :family")
    int revokeFamily(@Param("family") String family);

    @Modifying
    @Query("delete from UsedRefreshToken t where t.expiresAt < :now")
    int deleteExpired(@Param("now") LocalDateTime now);
}
