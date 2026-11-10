package com.bunyaminbanazili.berberrandevusistemi.sms;

import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class CustomerSmsServiceTest {

    private static final ZoneId ISTANBUL = ZoneId.of("Europe/Istanbul");
    private static final Instant NOW = Instant.parse("2024-06-15T07:00:00Z");

    private AppProperties props;
    private ApplicationEventPublisher events;
    private CustomerSmsService service;

    @BeforeEach
    void setUp() {
        props = mock(AppProperties.class);
        events = mock(ApplicationEventPublisher.class);
        // Mesaj metni (link dahil) gönderim kararından ÖNCE kurulur: adres her testte tanımlı olmalı
        when(props.publicBaseUrl()).thenReturn("https://randevu.app");
        Clock clock = Clock.fixed(NOW, ISTANBUL);
        service = new CustomerSmsService(props, events, clock);
    }

    private Appointment appointment(String phone, AppointmentSource source, LocalDateTime start) {
        Business business = new Business();
        business.setName("Usta Berber");
        business.setSlug("usta-berber");
        business.setSmsEnabled(true);

        Staff staff = new Staff();
        staff.setFullName("Ahmet Usta");

        Appointment a = new Appointment();
        a.setBusiness(business);
        a.setStaff(staff);
        a.setCustomerPhone(phone);
        a.setSource(source);
        a.setStartTime(start);
        a.setManageToken("tok123");
        return a;
    }

    private SmsMessage captureSingle() {
        ArgumentCaptor<SmsMessage> captor = ArgumentCaptor.forClass(SmsMessage.class);
        verify(events).publishEvent(captor.capture());
        return captor.getValue();
    }

    @Test
    void smsKapaliysaHicbirMetotSmsGondermez() {
        when(props.smsEnabled()).thenReturn(false);
        Appointment a = appointment("5321234567", AppointmentSource.ONLINE, LocalDateTime.of(2024, 6, 15, 14, 30));

        service.approved(a);
        service.rejected(a, "sebep");
        service.expired(a);
        service.canceledByBusiness(a);
        service.rescheduled(a);
        service.reminder(a);

        verifyNoInteractions(events);
    }

    @Test
    void isletmeSmsKapaliysaGondermez() {
        when(props.smsEnabled()).thenReturn(true);
        Appointment a = appointment("5321234567", AppointmentSource.ONLINE, LocalDateTime.of(2024, 6, 15, 14, 30));
        a.getBusiness().setSmsEnabled(false);

        service.approved(a);

        verifyNoInteractions(events);
    }

    @Test
    void manuelKaynakliRandevuyaSmsGitmez() {
        when(props.smsEnabled()).thenReturn(true);
        Appointment a = appointment("5321234567", AppointmentSource.MANUAL, LocalDateTime.of(2024, 6, 15, 14, 30));

        service.approved(a);

        verifyNoInteractions(events);
    }

    @Test
    void telefonYoksaSmsGitmez() {
        when(props.smsEnabled()).thenReturn(true);
        Appointment a = appointment(null, AppointmentSource.ONLINE, LocalDateTime.of(2024, 6, 15, 14, 30));

        service.approved(a);

        verifyNoInteractions(events);
    }

    @Test
    void yabanciNumarayaSmsGitmez() {
        when(props.smsEnabled()).thenReturn(true);
        Appointment a = appointment("+441234567890", AppointmentSource.ONLINE, LocalDateTime.of(2024, 6, 15, 14, 30));

        service.approved(a);

        verifyNoInteractions(events);
    }

    @Test
    void onaylandiMesajiIsletmeAdiOnaylandiSaatiVeLinkiIcerir() {
        when(props.smsEnabled()).thenReturn(true);
        when(props.publicBaseUrl()).thenReturn("https://randevu.app");
        Appointment a = appointment("5321234567", AppointmentSource.ONLINE, LocalDateTime.of(2024, 6, 15, 14, 30));

        service.approved(a);

        SmsMessage msg = captureSingle();
        assertThat(msg.phone()).isEqualTo("5321234567");
        assertThat(msg.kind()).isEqualTo("APPROVED");
        assertThat(msg.text())
                .contains("Usta Berber")
                .contains("onaylandı")
                .contains("bugün 14:30")
                .contains("/r/tok123");
    }

    @Test
    void reddedildiGerekceyleUygunDegilVeNotIcerir() {
        when(props.smsEnabled()).thenReturn(true);
        when(props.publicBaseUrl()).thenReturn("https://randevu.app");
        Appointment a = appointment("5321234567", AppointmentSource.ONLINE, LocalDateTime.of(2024, 6, 15, 14, 30));

        service.rejected(a, "o saat dolu");

        SmsMessage msg = captureSingle();
        assertThat(msg.kind()).isEqualTo("REJECTED");
        assertThat(msg.text())
                .contains("uygun değil")
                .contains("Not:")
                .contains("o saat dolu");
    }

    @Test
    void reddedildiGerekcesizNotIcerMez() {
        when(props.smsEnabled()).thenReturn(true);
        when(props.publicBaseUrl()).thenReturn("https://randevu.app");
        Appointment a = appointment("5321234567", AppointmentSource.ONLINE, LocalDateTime.of(2024, 6, 15, 14, 30));

        service.rejected(a, null);

        SmsMessage msg = captureSingle();
        assertThat(msg.text())
                .contains("uygun değil")
                .doesNotContain("Not:");
    }

    @Test
    void uzunGerekceKisaltilirVeUcNoktaIleBiter() {
        when(props.smsEnabled()).thenReturn(true);
        when(props.publicBaseUrl()).thenReturn("https://randevu.app");
        Appointment a = appointment("5321234567", AppointmentSource.ONLINE, LocalDateTime.of(2024, 6, 15, 14, 30));
        String longReason = "a".repeat(100);

        service.rejected(a, longReason);

        SmsMessage msg = captureSingle();
        String text = msg.text();
        int notIdx = text.indexOf("Not: ");
        int endIdx = text.indexOf(".", notIdx);
        String shortened = text.substring(notIdx + 5, endIdx);
        assertThat(shortened).hasSize(60).endsWith("…");
    }

    @Test
    void isletmeIptalEttiMesajiIptalEdildiVeIsletmeLinkiIcerir() {
        when(props.smsEnabled()).thenReturn(true);
        when(props.publicBaseUrl()).thenReturn("https://randevu.app");
        Appointment a = appointment("5321234567", AppointmentSource.ONLINE, LocalDateTime.of(2024, 6, 15, 14, 30));

        service.canceledByBusiness(a);

        SmsMessage msg = captureSingle();
        assertThat(msg.kind()).isEqualTo("CANCELED");
        assertThat(msg.text())
                .contains("iptal edildi")
                .contains("/b/usta-berber");
    }

    @Test
    void bugunVeYarinTarihBicimiDogru() {
        when(props.smsEnabled()).thenReturn(true);
        when(props.publicBaseUrl()).thenReturn("https://randevu.app");
        Appointment today = appointment("5321234567", AppointmentSource.ONLINE, LocalDateTime.of(2024, 6, 15, 14, 30));
        Appointment tomorrow = appointment("5321234567", AppointmentSource.ONLINE, LocalDateTime.of(2024, 6, 16, 10, 0));

        service.approved(today);
        service.approved(tomorrow);

        ArgumentCaptor<SmsMessage> captor = ArgumentCaptor.forClass(SmsMessage.class);
        verify(events, times(2)).publishEvent(captor.capture());
        List<SmsMessage> msgs = captor.getAllValues();
        assertThat(msgs.get(0).text()).contains("bugün 14:30");
        assertThat(msgs.get(1).text()).contains("yarın 10:00");
    }

    @Test
    void publicBaseUrlSondaEgikCizgiOlsaDaCiftEgikCizgiOlmaz() {
        when(props.smsEnabled()).thenReturn(true);
        when(props.publicBaseUrl()).thenReturn("https://randevu.app/");
        Appointment a = appointment("5321234567", AppointmentSource.ONLINE, LocalDateTime.of(2024, 6, 15, 14, 30));

        service.approved(a);

        SmsMessage msg = captureSingle();
        assertThat(msg.text())
                .contains("https://randevu.app/r/tok123")
                .doesNotContain("//r/");
    }
}
