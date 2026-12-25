package com.bunyaminbanazili.berberrandevusistemi.enums;

/** Kart aboneliğinin durumu. */
public enum CardSubscriptionStatus {

    /** Kart formu açıldı, sonuç bekleniyor. */
    FORM,

    /** Kart alındı, ödenmiş/ücretsiz süre bitince çekilecek. */
    SCHEDULED,

    /** Abonelik işliyor. */
    ACTIVE,

    /** Son çekim başarısız. */
    PAST_DUE,

    /** Bitti. */
    CANCELED
}
