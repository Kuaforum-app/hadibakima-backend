package com.bunyaminbanazili.berberrandevusistemi.response;

import java.time.LocalDate;

/** Takvimde günleri gri/aktif göstermek için. */
public record DayAvailabilityResponse(LocalDate date, boolean available, int freeSlotCount) {
}
