package com.bunyaminbanazili.berberrandevusistemi.notification;

import com.bunyaminbanazili.berberrandevusistemi.entity.DeviceToken;
import com.bunyaminbanazili.berberrandevusistemi.repository.DeviceTokenRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.StaffRepository;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

/** Telefonların bildirim adreslerinin kaydı. Aynı telefonla başka hesaba girilirse cihaz yeni hesaba geçer. */
@Service
public class DeviceService {

    private final DeviceTokenRepository devices;
    private final StaffRepository staffRepository;
    private final Clock clock;

    public DeviceService(DeviceTokenRepository devices, StaffRepository staffRepository, Clock clock) {
        this.devices = devices;
        this.staffRepository = staffRepository;
        this.clock = clock;
    }

    @Transactional
    public void register(CustomUserDetails user, String token, String platform) {
        DeviceToken d = devices.findByToken(token.trim()).orElseGet(DeviceToken::new);
        d.setToken(token.trim());
        d.setStaff(staffRepository.getReferenceById(user.getStaffId()));
        d.setPlatform(platform == null || platform.isBlank() ? null : platform.trim().toLowerCase());
        d.setUpdatedAt(LocalDateTime.now(clock));
        devices.save(d);
    }

    /** Çıkış yapılırken: bu telefona artık bildirim gitmesin. */
    @Transactional
    public void unregister(CustomUserDetails user, String token) {
        devices.deleteByTokenAndStaffId(token.trim(), user.getStaffId());
    }
}
