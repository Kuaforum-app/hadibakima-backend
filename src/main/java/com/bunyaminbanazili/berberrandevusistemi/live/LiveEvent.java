package com.bunyaminbanazili.berberrandevusistemi.live;

import java.util.Set;

/**
 * Açık uygulamalara anlık gönderilen olay.
 * Alıcılar: işletmenin sahibi (her zaman) + staffIds içindeki berberler.
 * title boşsa sadece "listeyi tazele" sinyalidir, uygulama bildirim göstermez.
 */
public record LiveEvent(Long businessId, Set<Long> staffIds, String type, String title, String body,
                        Long appointmentId, String date) {
}
