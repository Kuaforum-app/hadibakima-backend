package com.bunyaminbanazili.berberrandevusistemi.enums;

import java.time.LocalDate;

/** Kart aboneliğinin çekim periyodu. */
public enum BillingPeriod {

    /** Her ay bir çekim. */
    AYLIK,

    /** Yılda bir çekim. */
    YILLIK;

    /** Verilen tarihe bir periyot ekler. */
    public LocalDate addTo(LocalDate d) {
        return this == AYLIK ? d.plusMonths(1) : d.plusYears(1);
    }
}
