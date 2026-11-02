package com.bunyaminbanazili.berberrandevusistemi.response;

import java.time.LocalDateTime;

/** Manuel randevu eklerken önerilen müşteri (daha önce gelmiş). */
public record CustomerSummaryResponse(String name, String phone, Long visitCount, LocalDateTime lastVisit) {
}
