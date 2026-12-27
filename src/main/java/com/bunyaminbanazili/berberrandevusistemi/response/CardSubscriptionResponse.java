package com.bunyaminbanazili.berberrandevusistemi.response;

import com.bunyaminbanazili.berberrandevusistemi.enums.BillingPeriod;
import com.bunyaminbanazili.berberrandevusistemi.enums.SubscriptionPlan;

import java.time.LocalDate;

/** İşletme sahibinin kart aboneliği özeti. */
public record CardSubscriptionResponse(
        boolean available,
        String status,
        SubscriptionPlan plan,
        BillingPeriod period,
        LocalDate nextChargeOn,
        LocalDate graceEndsOn,
        LocalDate endsAt,
        boolean trial,
        boolean chargesNow,
        SubscriptionPlan currentPlan) {
}
