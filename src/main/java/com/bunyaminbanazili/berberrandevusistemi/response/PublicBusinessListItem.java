package com.bunyaminbanazili.berberrandevusistemi.response;

/** Web ana sayfasındaki işletme listesi için kısa kart (T8). Kişisel veri içermez. */
public record PublicBusinessListItem(
        String name,
        String slug,
        String avatarUrl,
        String coverImageUrl,
        String address
) {
}
