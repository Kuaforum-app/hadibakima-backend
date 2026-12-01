package com.bunyaminbanazili.berberrandevusistemi.notification;

import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.entity.NotificationLog;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus;
import com.bunyaminbanazili.berberrandevusistemi.repository.AppointmentRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.NotificationLogRepository;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static com.bunyaminbanazili.berberrandevusistemi.notification.NotificationFeedService.State.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class NotificationFeedRangeTest {

    @Mock
    NotificationLogRepository logs;
    @Mock
    AppointmentRepository appointments;

    NotificationFeedService feed;
    Clock fixedClock;
    LocalDateTime now;
    CustomUserDetails owner;
    CustomUserDetails staff;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        fixedClock = Clock.fixed(Instant.parse("2026-12-02T09:00:00Z"), ZoneId.of("Europe/Istanbul"));
        // now = 2026-12-02T12:00 yerel (Europe/Istanbul = UTC+3)
        now = LocalDateTime.of(2026, 12, 2, 12, 0);
        feed = new NotificationFeedService(logs, appointments, fixedClock);
        owner = new CustomUserDetails(1L, 3L, "o@b.com", "x", "OWNER", true);
        staff = new CustomUserDetails(2L, 3L, "s@b.com", "x", "STAFF", true);
    }

    private NotificationLog log(Long id, String type, Long appointmentId, Long staffId, LocalDateTime createdAt) {
        NotificationLog n = new NotificationLog();
        ReflectionTestUtils.setField(n, "id", id);
        n.setBusinessId(3L);
        n.setType(type);
        n.setTitle("title");
        n.setBody("body");
        n.setAppointmentId(appointmentId);
        n.setStaffId(staffId);
        n.setCreatedAt(createdAt);
        return n;
    }

    private Appointment appt(Long id, AppointmentStatus status) {
        Appointment a = new Appointment();
        ReflectionTestUtils.setField(a, "id", id);
        a.setStatus(status);
        a.setStartTime(now.plusHours(2));
        return a;
    }

    @Test
    void pending_requestPending_returnsAction() {
        LocalDateTime yesterday = now.minusDays(1);
        NotificationLog n = log(10L, "REQUEST", 100L, 1L, yesterday);
        when(logs.findForDay(eq(3L), any(), any(), any())).thenReturn(List.of(n));
        when(appointments.findByBusinessIdAndIdIn(eq(3L), any())).thenReturn(List.of(appt(100L, AppointmentStatus.PENDING)));

        List<NotificationFeedService.FeedItem> result = feed.pending(owner, 7);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).state()).isEqualTo(ACTION);
        assertThat(result.get(0).stateLabel()).isEqualTo("Onay bekliyor");
        assertThat(result.get(0).appointmentId()).isEqualTo(100L);

        List<NotificationFeedService.FeedItem> hist = feed.history(owner, 30, null, 50);
        assertThat(hist).isEmpty();
    }

    @Test
    void pending_requestConfirmed_returnsEmpty_historyReturnsDone() {
        LocalDateTime yesterday = now.minusDays(1);
        NotificationLog n = log(10L, "REQUEST", 100L, 1L, yesterday);
        when(logs.findForDay(eq(3L), any(), any(), any())).thenReturn(List.of(n));
        when(appointments.findByBusinessIdAndIdIn(eq(3L), any())).thenReturn(List.of(appt(100L, AppointmentStatus.CONFIRMED)));

        List<NotificationFeedService.FeedItem> pending = feed.pending(owner, 7);
        assertThat(pending).isEmpty();

        List<NotificationFeedService.FeedItem> hist = feed.history(owner, 30, null, 50);
        assertThat(hist).hasSize(1);
        assertThat(hist.get(0).state()).isEqualTo(DONE);
        assertThat(hist.get(0).stateLabel()).isEqualTo("Onaylandı");
    }

    @Test
    void staffFilter_passedToRepository() {
        LocalDateTime yesterday = now.minusDays(1);
        NotificationLog n = log(10L, "REQUEST", 100L, 2L, yesterday);
        when(logs.findForDay(eq(3L), any(), any(), any())).thenReturn(List.of(n));
        when(appointments.findByBusinessIdAndIdIn(eq(3L), any())).thenReturn(List.of(appt(100L, AppointmentStatus.PENDING)));

        feed.pending(staff, 7);

        ArgumentCaptor<Long> staffCaptor = ArgumentCaptor.forClass(Long.class);
        verify(logs).findForDay(eq(3L), staffCaptor.capture(), any(), any());
        assertThat(staffCaptor.getValue()).isEqualTo(2L);

        feed.pending(owner, 7);
        verify(logs, times(2)).findForDay(eq(3L), staffCaptor.capture(), any(), any());
        assertThat(staffCaptor.getAllValues()).containsExactly(2L, 2L, null);
    }

    @Test
    void history_limit_respected() {
        LocalDateTime t1 = now.minusDays(2);
        LocalDateTime t2 = now.minusDays(1);
        LocalDateTime t3 = now.minusHours(1);
        NotificationLog n1 = log(1L, "CANCELED", 100L, 1L, t1);
        NotificationLog n2 = log(2L, "CANCELED", 101L, 1L, t2);
        NotificationLog n3 = log(3L, "CANCELED", 102L, 1L, t3);
        when(logs.findForDay(eq(3L), any(), any(), any())).thenReturn(List.of(n1, n2, n3));
        when(appointments.findByBusinessIdAndIdIn(eq(3L), any())).thenReturn(List.of(
                appt(100L, AppointmentStatus.CANCELED),
                appt(101L, AppointmentStatus.CANCELED),
                appt(102L, AppointmentStatus.CANCELED)
        ));

        List<NotificationFeedService.FeedItem> hist = feed.history(owner, 30, null, 2);
        assertThat(hist).hasSize(2);
        // en yeni önce: n3, n2
        assertThat(hist.get(0).id()).isEqualTo(3L);
        assertThat(hist.get(1).id()).isEqualTo(2L);
    }

    @Test
    void history_before_passedAsTo() {
        LocalDateTime before = now.minusHours(1);
        NotificationLog n = log(10L, "CANCELED", 100L, 1L, now.minusDays(2));
        when(logs.findForDay(eq(3L), any(), any(), any())).thenReturn(List.of(n));
        when(appointments.findByBusinessIdAndIdIn(eq(3L), any())).thenReturn(List.of(appt(100L, AppointmentStatus.CANCELED)));

        feed.history(owner, 30, before, 50);

        ArgumentCaptor<LocalDateTime> toCaptor = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(logs).findForDay(eq(3L), any(), any(), toCaptor.capture());
        assertThat(toCaptor.getValue()).isEqualTo(before);
    }
}
