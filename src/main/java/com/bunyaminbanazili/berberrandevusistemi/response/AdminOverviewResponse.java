package com.bunyaminbanazili.berberrandevusistemi.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record AdminOverviewResponse(
        long totalBusinesses,
        long activeTrials,
        long paying,
        long trialsEndingIn7Days,
        long expired,
        long stopped,
        long newLast7Days,
        long usedLast30Days,
        BigDecimal revenueThisMonth,
        BigDecimal revenueLastMonth,
        List<AdminBusinessResponse> followUpsDue,
        /**
         * Kapatılmamış KART_FAZLA kayıtları, eskiden yeniye; işletme silinmiş olabilir.
         */
        List<AuditLogResponse> cardDuplicates
) {
}
