package com.bunyaminbanazili.berberrandevusistemi.billing;

import com.bunyaminbanazili.berberrandevusistemi.account.MailMessage;
import com.bunyaminbanazili.berberrandevusistemi.entity.CustomerMessage;
import com.bunyaminbanazili.berberrandevusistemi.notification.SubscriptionReminderJob;
import com.bunyaminbanazili.berberrandevusistemi.repository.CustomerMessageRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@RecordApplicationEvents
class RenewalNoticeLineClosedTest extends CardSubscriptionTestBase {

    @Autowired ApplicationEvents events;
    @Autowired SubscriptionReminderJob job;
    @Autowired RenewalNotice notice;
    @Autowired CustomerMessageRepository messages;

    @BeforeEach
    void clearMessages() {
        messages.deleteAll();
        onlyThisBusiness();
    }

    private void activeCard() throws Exception {
        endsAt(DAY.minusDays(10), false);
        String t = checkout("PRO", "AYLIK");
        IYZICO.fill(t);
        comeBack(t);
    }

    private void runOn(LocalDate day) {
        CLOCK.set(day.atTime(10, 5));
        job.remind(day);
        notice.run();
    }

    private List<CustomerMessage> row() {
        return messages.findAll().stream()
                .filter(m -> m.getBusinessId() == businessId)
                .filter(m -> m.getType() != null && m.getType().startsWith("RENEWAL_"))
                .toList();
    }

    private List<MailMessage> mails() {
        return events.stream(MailMessage.class)
                .filter(m -> m.subject() != null
                        && (m.subject().contains("yenileniyor") || m.subject().contains("bitiyor")))
                .toList();
    }

    @Test
    void hatKapali_epostaGider() throws Exception {
        activeCard();
        LocalDate end = business().getSubscriptionEndsAt();
        LocalDate day = end.minusDays(1);
        runOn(day);

        assertThat(mails()).hasSize(1);
        assertThat(row()).hasSize(1);
        CustomerMessage m = row().get(0);
        assertThat(m.getStatus()).isEqualTo("MAILED");
        assertThat(m.getWaMessageId()).isNull();

        CLOCK.set(day.atTime(10, 5));
        notice.run();
        assertThat(mails()).hasSize(1);
    }
}
