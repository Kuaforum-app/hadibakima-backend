package com.bunyaminbanazili.berberrandevusistemi.sms;

import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** G-032: SMS kötüye kullanımına karşı günlük sınırlar. */
class CustomerSmsLimitTest {

    private static final ZoneId ISTANBUL = ZoneId.of("Europe/Istanbul");

    /** Testte günü ileri almak için elle oynatılan saat. */
    static final class MovableClock extends Clock {
        private Instant now;
        MovableClock(Instant start) { this.now = start; }
        void advance(Duration d) { now = now.plus(d); }
        @Override public ZoneId getZone() { return ISTANBUL; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    private ApplicationEventPublisher events;
    private MovableClock clock;
    private CustomerSmsService service;

    @BeforeEach
    void setUp() {
        AppProperties props = mock(AppProperties.class);
        when(props.smsEnabled()).thenReturn(true);
        when(props.publicBaseUrl()).thenReturn("https://randevu.app");
        events = mock(ApplicationEventPublisher.class);
        clock = new MovableClock(Instant.parse("2026-11-10T07:00:00Z"));
        service = new CustomerSmsService(props, events, clock);
    }

    private Appointment appointment(long businessId, boolean trial, String phone) {
        Business business = new Business();
        business.setId(businessId);
        business.setName("Usta Berber");
        business.setSlug("usta-berber");
        business.setSmsEnabled(true);
        business.setTrial(trial);
        Staff staff = new Staff();
        staff.setFullName("Ahmet Usta");
        Appointment a = new Appointment();
        a.setBusiness(business);
        a.setStaff(staff);
        a.setCustomerPhone(phone);
        a.setSource(AppointmentSource.ONLINE);
        a.setStartTime(LocalDateTime.of(2026, 11, 12, 10, 0));
        a.setManageToken("tok");
        return a;
    }

    @Test
    void ayniNumarayaGundeDorduncuSmsGitmez() {
        Appointment a = appointment(1L, false, "5321234567");
        for (int i = 0; i < CustomerSmsService.PHONE_DAILY_LIMIT + 2; i++) service.expired(a);
        verify(events, times(CustomerSmsService.PHONE_DAILY_LIMIT)).publishEvent(any(SmsMessage.class));
    }

    @Test
    void numaraSiniriTumIsletmelerdeOrtaktir() {
        service.expired(appointment(1L, false, "5321234567"));
        service.expired(appointment(2L, false, "5321234567"));
        service.expired(appointment(3L, false, "5321234567"));
        service.expired(appointment(4L, false, "5321234567"));
        verify(events, times(3)).publishEvent(any(SmsMessage.class));
    }

    @Test
    void denemeIsletmesininYirmiBirinciSmsiGitmez() {
        for (int i = 0; i < CustomerSmsService.TRIAL_BUSINESS_DAILY_LIMIT + 1; i++) {
            service.expired(appointment(7L, true, "53200000" + String.format("%02d", i)));
        }
        verify(events, times(CustomerSmsService.TRIAL_BUSINESS_DAILY_LIMIT)).publishEvent(any(SmsMessage.class));
    }

    @Test
    void ucretliIsletmeyeIsletmeSiniriUygulanmaz() {
        for (int i = 0; i < 25; i++) {
            service.expired(appointment(8L, false, "53200000" + String.format("%02d", i)));
        }
        verify(events, times(25)).publishEvent(any(SmsMessage.class));
    }

    @Test
    void ertesiGunSayaclarSifirlanir() {
        Appointment a = appointment(1L, true, "5321234567");
        for (int i = 0; i < 4; i++) service.expired(a);
        verify(events, times(3)).publishEvent(any(SmsMessage.class));

        clock.advance(Duration.ofDays(1));
        service.expired(a);
        verify(events, times(4)).publishEvent(any(SmsMessage.class));
    }

    @Test
    void sinirAsilincaHataFirlatilmaz() {
        Appointment a = appointment(1L, false, "5321234567");
        for (int i = 0; i < 3; i++) service.approved(a);
        assertThatCode(() -> {
            service.rejected(a, "dolu");
            service.reminder(a);
        }).doesNotThrowAnyException();
    }
}
