package com.bunyaminbanazili.berberrandevusistemi.notification;

import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.bunyaminbanazili.berberrandevusistemi.repository.AppointmentRepository;
import com.bunyaminbanazili.berberrandevusistemi.notification.whatsapp.CustomerMessageSender;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ScheduledStepIsolationTest {

    @Test
    void tickCalismayaDevamEderBirAdimHataVersa() {
        AppointmentRepository appointments = mock(AppointmentRepository.class);
        NotificationService notifications = mock(NotificationService.class);
        AppProperties props = mock(AppProperties.class);
        CustomerMessageSender customerMessages = mock(CustomerMessageSender.class);
        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        TransactionStatus status = mock(TransactionStatus.class);

        Clock clock = Clock.fixed(Instant.parse("2024-01-01T10:00:00Z"), ZoneId.of("UTC"));

        when(props.requestJobsEnabled()).thenReturn(true);
        when(appointments.findPendingNeedingReminder(any(), any())).thenThrow(new RuntimeException("boom"));
        when(txManager.getTransaction(any(TransactionDefinition.class))).thenReturn(status);

        RequestJobs jobs = new RequestJobs(appointments, notifications, props, clock, txManager, customerMessages);

        assertThatCode(jobs::tick).doesNotThrowAnyException();

        verify(appointments).findExpiredProposals(any());
        verify(appointments).findOverduePending(any());
        verify(appointments).findConfirmedNeedingStaffReminder(any(), any());
    }
}
