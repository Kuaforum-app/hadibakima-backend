package com.bunyaminbanazili.berberrandevusistemi.notification;

import com.bunyaminbanazili.berberrandevusistemi.entity.DeviceToken;
import com.bunyaminbanazili.berberrandevusistemi.repository.DeviceTokenRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.StaffRepository;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * Telefonların bildirim adreslerinin kaydı.
 * Jeton başka hesaba bağlıysa, yalnızca aynı installationId ile taşınır.
 * Eski kayıtlarda installationId null olabilir (geçiş dönemi).
 */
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
    public void register(CustomUserDetails user, String token, String platform, String installationId) {
        String trimmedToken = token.trim();
        String trimmedInstallationId = (installationId != null && !installationId.isBlank()) ? installationId.trim() : null;
        String trimmedPlatform = (platform == null || platform.isBlank()) ? null : platform.trim().toLowerCase();

        DeviceToken d = devices.findByToken(trimmedToken).orElseGet(DeviceToken::new);
        boolean isNew = d.getId() == null;

        if (isNew) {
            d.setToken(trimmedToken);
            d.setStaff(staffRepository.getReferenceById(user.getStaffId()));
            d.setPlatform(trimmedPlatform);
            d.setUpdatedAt(LocalDateTime.now(clock));
            d.setInstallationId(trimmedInstallationId);
            devices.save(d);
            return;
        }

        Long currentStaffId = d.getStaff().getId();
        Long callerStaffId = user.getStaffId();

        if (currentStaffId.equals(callerStaffId)) {
            d.setPlatform(trimmedPlatform);
            d.setUpdatedAt(LocalDateTime.now(clock));
            if (trimmedInstallationId != null) {
                d.setInstallationId(trimmedInstallationId);
            }
            devices.save(d);
            return;
        }

        String existingInstallationId = d.getInstallationId();
        if (existingInstallationId == null) {
            d.setStaff(staffRepository.getReferenceById(callerStaffId));
            d.setPlatform(trimmedPlatform);
            d.setUpdatedAt(LocalDateTime.now(clock));
            d.setInstallationId(trimmedInstallationId);
            devices.save(d);
            return;
        }

        if (existingInstallationId.equals(trimmedInstallationId)) {
            d.setStaff(staffRepository.getReferenceById(callerStaffId));
            d.setPlatform(trimmedPlatform);
            d.setUpdatedAt(LocalDateTime.now(clock));
            d.setInstallationId(trimmedInstallationId);
            devices.save(d);
            return;
        }
    }

    /** Çıkış yapılırken: bu telefona artık bildirim gitmesin. */
    @Transactional
    public void unregister(CustomUserDetails user, String token) {
        devices.deleteByTokenAndStaffId(token.trim(), user.getStaffId());
    }
}
