package com.bunyaminbanazili.berberrandevusistemi.request;

import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateStatusRequest(@NotNull(message = "Durum boş olamaz") AppointmentStatus status) {
}
