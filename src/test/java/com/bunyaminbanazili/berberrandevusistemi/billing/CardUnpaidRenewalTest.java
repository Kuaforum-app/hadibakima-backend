package com.bunyaminbanazili.berberrandevusistemi.billing;

import com.bunyaminbanazili.berberrandevusistemi.enums.CardSubscriptionStatus;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CardUnpaidRenewalTest extends CardSubscriptionTestBase {

    private static final String PRO = "PRO";
    private static final String AYLIK = "AYLIK";

    @Test
    void yenilemeCekilemez_waitingDonemdeFailedDeneme_pastDueVeRetry() throws Exception {
        endsAt(DAY.minusDays(10), false);
        String token = checkout(PRO, AYLIK);
        IYZICO.fill(token);
        assertThat(comeBack(token)).isEqualTo("tamam");
        LocalDate d = business().getSubscriptionEndsAt();
        String sub = card().getSubscriptionRef();

        CLOCK.set(d.atTime(3, 5));
        IYZICO.cardWorks = false;
        IYZICO.failedStaysWaiting = true;
        IYZICO.renew(sub);
        sync.syncAll();
        assertThat(card().getStatus()).isEqualTo(CardSubscriptionStatus.PAST_DUE);
        assertThat(business().getSubscriptionEndsAt()).isEqualTo(d.plusDays(3));
        assertThat(subscriptionNotices("Kartından ödeme alınamadı")).isEqualTo(1);
        assertThat(state().path("graceEndsOn").asText()).isEqualTo(d.plusDays(3).toString());

        CLOCK.set(d.atTime(11, 5));
        sync.syncAll();
        assertThat(IYZICO.count("retry " + lastOrder(sub))).isZero();

        CLOCK.set(d.plusDays(1).atTime(10, 5));
        sync.syncAll();
        assertThat(IYZICO.count("retry " + lastOrder(sub))).isEqualTo(1);
        assertThat(subscriptionNotices("Kartından ödeme alınamadı")).isEqualTo(1);

        CLOCK.set(d.plusDays(2).atTime(10, 5));
        IYZICO.cardWorks = true;
        sync.syncAll();
        assertThat(card().getStatus()).isEqualTo(CardSubscriptionStatus.ACTIVE);
        assertThat(business().getSubscriptionEndsAt()).isEqualTo(d.plusMonths(1));
        assertThat(card().getPastDueSince()).isNull();
        assertThat(cardPayments()).hasSize(2);
    }

    private String lastOrder(String sub) {
        List<String> refs = IYZICO.orderRefs(sub);
        return refs.get(refs.size() - 1);
    }
}
