package com.bunyaminbanazili.berberrandevusistemi.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Mobil uygulamanın bildirim adresini (Expo push token) kaydetmesi. */
public record RegisterDeviceRequest(
        @NotBlank(message = "Cihaz anahtarı boş olamaz") @Size(max = 255) String token,
        @Size(max = 20) String platform,
        @Size(max = 64) String installationId
) {
}
