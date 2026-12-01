package com.bunyaminbanazili.berberrandevusistemi.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import java.time.LocalTime;
import java.util.List;
import java.util.Set;

/** Berberin kendi profilini güncellemesi. Boş (null) gönderilen alanlar değişmez. */
public record UpdateMyProfileRequest(
        @Size(max = 80) String fullName,
        @Size(max = 20, message = "Telefon en fazla 20 karakter olabilir") @Pattern(regexp = "^[0-9 +()-]*$", message = "Telefon yalnız rakam, boşluk ve + ( ) - içerebilir") String phoneNumber,
        @Size(max = 80) String title,
        @Size(max = 2000) String bio,
        String avatarUrl,
        @Min(0) @Max(80) Integer experienceYears,
        List<String> certificates,
        List<String> portfolioImages,
        LocalTime workStartTime,
        LocalTime workEndTime,
        Set<Integer> offDays,
        /** true gönderilirse kendi saatleri silinir ve işletme saatleri geçerli olur. */
        Boolean useBusinessHours
) {
}
