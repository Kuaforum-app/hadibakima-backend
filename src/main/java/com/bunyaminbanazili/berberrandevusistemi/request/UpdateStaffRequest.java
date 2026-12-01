package com.bunyaminbanazili.berberrandevusistemi.request;

import com.bunyaminbanazili.berberrandevusistemi.validation.StrongPassword;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalTime;
import java.util.List;
import java.util.Set;

/** İşletme sahibinin bir çalışanı düzenlemesi. Boş (null) alanlar değişmez. */
public record UpdateStaffRequest(
        @Size(max = 80) String fullName,
        @Size(max = 20, message = "Telefon en fazla 20 karakter olabilir") @Pattern(regexp = "^[0-9 +()-]*$", message = "Telefon yalnız rakam, boşluk ve + ( ) - içerebilir") String phoneNumber,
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
