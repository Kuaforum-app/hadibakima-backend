package com.bunyaminbanazili.berberrandevusistemi.response;

import com.bunyaminbanazili.berberrandevusistemi.enums.BusinessAudience;
import com.bunyaminbanazili.berberrandevusistemi.enums.BusinessCategory;

/**
 * Web işletme listesi için kısa kart (T8). Kişisel veri içermez.
 * latitude/longitude işletmenin kendi paylaştığı konumdur (işletme sayfasında da açık); listede harita ve
 * "yakınımdakiler" sıralaması için kullanılır. Konum girilmemişse null.
 */
public record PublicBusinessListItem(
        String name,
        String slug,
        String avatarUrl,
        String coverImageUrl,
        String address,
        Double latitude,
        Double longitude,
        BusinessCategory category,
        BusinessAudience audience
) {
}
