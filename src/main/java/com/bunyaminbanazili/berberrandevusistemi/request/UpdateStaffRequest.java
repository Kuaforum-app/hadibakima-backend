package com.bunyaminbanazili.berberrandevusistemi.request;

import com.bunyaminbanazili.berberrandevusistemi.validation.StrongPassword;
import jakarta.validation.constraints.Size;

import java.time.LocalTime;
import java.util.List;
import java.util.Set;

/** İşletme sahibinin bir çalışanı düzenlemesi. Boş (null) alanlar değişmez. */
public record UpdateStaffRequest(
        @Size(max = 80) String fullName,
        String phoneNumber,
        @Size(max = 80) String title,
        Boolean active,
        LocalTime workStartTime,
        LocalTime workEndTime,
        Set<Integer> offDays,
        Boolean useBusinessHours,
        List<Long> serviceIds,
        Integer sortOrder,
        @StrongPassword String newPassword
) {
}
