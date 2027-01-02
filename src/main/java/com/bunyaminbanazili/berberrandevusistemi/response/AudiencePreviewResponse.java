package com.bunyaminbanazili.berberrandevusistemi.response;

/** Duyuru oluştururken her hedef kitlede kaç müşterinin bulunduğunu canlı gösterir. */
public record AudiencePreviewResponse(
        long all,
        long upcoming,
        long overdue,
        long regular
) {
}
