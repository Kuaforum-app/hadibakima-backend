package com.bunyaminbanazili.berberrandevusistemi.repository;

import com.bunyaminbanazili.berberrandevusistemi.entity.DeviceToken;
import com.bunyaminbanazili.berberrandevusistemi.enums.StaffRole;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface DeviceTokenRepository extends JpaRepository<DeviceToken, Long> {

    Optional<DeviceToken> findByToken(String token);

    /** Bildirimi alacak cihazlar: randevunun berberi + işletme sahibi (aktif hesaplar). */
    @Query("""
            select distinct d.token from DeviceToken d join d.staff s
            where s.active = true
              and (s.id = :staffId or (s.business.id = :businessId and s.role = :ownerRole))
            """)
    List<String> findRecipientTokens(@Param("staffId") Long staffId,
                                     @Param("businessId") Long businessId,
                                     @Param("ownerRole") StaffRole ownerRole);

    /**
     * Bildirimi alacak cihazlar: randevunun berberi + işletme sahibi (aktif hesaplar).
     * iPhone dışındaki cihazlar: platformu bilinmeyen eski kayıt Android sayılır
     * (iPhone uygulaması platformu her zaman gönderir).
     */
    @Query("""
            select distinct d.token from DeviceToken d join d.staff s
            where s.active = true
              and (s.id = :staffId or (s.business.id = :businessId and s.role = :ownerRole))
              and (d.platform is null or d.platform <> 'ios')
            """)
    List<String> findRecipientTokensExceptIos(@Param("staffId") Long staffId,
                                              @Param("businessId") Long businessId,
                                              @Param("ownerRole") StaffRole ownerRole);

    @Modifying
    @Transactional
    @Query("delete from DeviceToken d where d.token in :tokens")
    int deleteByTokens(@Param("tokens") Collection<String> tokens);

    @Modifying
    @Transactional
    @Query("delete from DeviceToken d where d.token = :token and d.staff.id = :staffId")
    int deleteByTokenAndStaffId(@Param("token") String token, @Param("staffId") Long staffId);
}
