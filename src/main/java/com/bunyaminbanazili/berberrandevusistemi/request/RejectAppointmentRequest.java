package com.bunyaminbanazili.berberrandevusistemi.request;

import jakarta.validation.constraints.Size;

/** Berberin isteği reddetmesi. reason müşteriye gösterilir (örn. "O saatte doluyum, 16:00 uygun"). */
public record RejectAppointmentRequest(@Size(max = 300) String reason) {
}
