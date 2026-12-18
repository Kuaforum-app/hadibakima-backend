package com.bunyaminbanazili.berberrandevusistemi.request;

import com.bunyaminbanazili.berberrandevusistemi.enums.BusinessAudience;
import com.bunyaminbanazili.berberrandevusistemi.enums.BusinessCategory;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalTime;
import java.util.List;
import java.util.Set;

/** İşletme sahibinin işletme profilini güncellemesi. Boş (null) alanlar değişmez. */
public record UpdateBusinessRequest(
        @Size(min = 2, max = 80) String name,
        /** Değiştirilemez: mevcut değerden farklıysa 400 (basılı QR kodlar bozulmasın). */
        @Pattern(regexp = "^[a-z0-9]+(-[a-z0-9]+)*$", message = "Kısa ad sadece küçük harf, rakam ve tire içerebilir")
        @Size(min = 3, max = 60) String slug,
        @Size(max = 20, message = "Telefon en fazla 20 karakter olabilir") @Pattern(regexp = "^[0-9 +()-]*$", message = "Telefon yalnız rakam, boşluk ve + ( ) - içerebilir") String phoneNumber,
        @Size(max = 300) String address,
        @Size(max = 2000) String bio,
        String avatarUrl,
        String coverImageUrl,
        @Pattern(regexp = "^#[0-9A-Fa-f]{6}$", message = "Renk #RRGGBB biçiminde olmalı") String coverColor,
        String instagramUrl,
        Double latitude,
        Double longitude,
        BusinessCategory category,
        BusinessAudience audience,
        List<String> galleryImages,
        List<String> videos,
        LocalTime workStartTime,
        LocalTime workEndTime,
        Set<Integer> closedDays,
        /** Müşterilere WhatsApp onay/hatırlatma mesajı gitsin mi (null: değişmez). */
        Boolean whatsappEnabled
) {
}
