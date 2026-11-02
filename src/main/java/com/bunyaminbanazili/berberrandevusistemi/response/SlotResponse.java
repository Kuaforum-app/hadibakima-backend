package com.bunyaminbanazili.berberrandevusistemi.response;

import java.time.LocalTime;
import java.util.List;

/** Müsait başlangıç saati ve o saatte müsait olan berberler. */
public record SlotResponse(LocalTime time, List<Long> staffIds) {
}
