package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.entity.TimeBlock;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus;
import com.bunyaminbanazili.berberrandevusistemi.repository.AppointmentRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.TimeBlockRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.*;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
// Ortak kurulum (saat, slot) her testte kullanılmıyor; katı mod bunu hata sayardı
@MockitoSettings(strictness = Strictness.LENIENT)
class AvailabilityServiceTest {

    @Mock
    private AppointmentRepository appointmentRepository;
    @Mock
    private TimeBlockRepository timeBlockRepository;
    @Mock
    private AppProperties appProperties;
    @Mock
    private Clock clock;

    private AvailabilityService service;

    private Business business;
    private Staff staff;

    private static final LocalDate TEST_DATE = LocalDate.of(2025, 1, 15); // Çarşamba (3)
    private static final LocalTime BUSINESS_OPEN = LocalTime.of(9, 0);
    private static final LocalTime BUSINESS_CLOSE = LocalTime.of(19, 0);
    private static final LocalTime STAFF_OPEN = LocalTime.of(10, 0);
    private static final LocalTime STAFF_CLOSE = LocalTime.of(18, 0);
    private static final LocalDateTime NOW = LocalDateTime.of(2025, 1, 15, 8, 0);

    @BeforeEach
    void setUp() {
        when(clock.instant()).thenReturn(NOW.atZone(ZoneId.systemDefault()).toInstant());
        when(clock.getZone()).thenReturn(ZoneId.systemDefault());
        when(appProperties.slotMinutes()).thenReturn(30);

        service = new AvailabilityService(appointmentRepository, timeBlockRepository, appProperties, clock);

        business = new Business();
        business.setId(1L);
        business.setWorkStartTime(BUSINESS_OPEN);
        business.setWorkEndTime(BUSINESS_CLOSE);
        business.setClosedDays(Set.of(7)); // Pazar kapalı

        staff = new Staff();
        staff.setId(10L);
        staff.setBusiness(business);
        staff.setWorkStartTime(STAFF_OPEN);
        staff.setWorkEndTime(STAFF_CLOSE);
        staff.setOffDays(Set.of(1)); // Pazartesi izinli
        staff.setActive(true);
    }

    // ==================== workingWindow TESTLERİ ====================

    @Test
    void workingWindow_isletmeKapaliGununde_bosDonmeli() throws Exception {
        // Pazar (7) işletme kapalı günü
        LocalDate pazar = LocalDate.of(2025, 1, 19);

        Optional<AvailabilityService.Window> window = service.workingWindow(staff, pazar);

        assertThat(window).isEmpty();
    }

    @Test
    void workingWindow_calisanIzinGununde_bosDonmeli() throws Exception {
        // Pazartesi (1) çalışan izin günü
        LocalDate pazartesi = LocalDate.of(2025, 1, 13);

        Optional<AvailabilityService.Window> window = service.workingWindow(staff, pazartesi);

        assertThat(window).isEmpty();
    }

    @Test
    void workingWindow_calisaninKendiSaatiVarsa_oncelikliKullanilmali() throws Exception {
        // Çalışanın kendi saatleri: 10:00-18:00
        Optional<AvailabilityService.Window> window = service.workingWindow(staff, TEST_DATE);

        assertThat(window).isPresent();
        assertThat(window.get().open()).isEqualTo(TEST_DATE.atTime(STAFF_OPEN));
        assertThat(window.get().close()).isEqualTo(TEST_DATE.atTime(STAFF_CLOSE));
    }

    @Test
    void workingWindow_calisanSaatiYoksa_isletmeSaatiKullanilmali() throws Exception {
        staff.setWorkStartTime(null);
        staff.setWorkEndTime(null);

        Optional<AvailabilityService.Window> window = service.workingWindow(staff, TEST_DATE);

        assertThat(window).isPresent();
        assertThat(window.get().open()).isEqualTo(TEST_DATE.atTime(BUSINESS_OPEN));
        assertThat(window.get().close()).isEqualTo(TEST_DATE.atTime(BUSINESS_CLOSE));
    }

    @Test
    void workingWindow_kapanis23_59_ise_geceYarisinaKadarAcikSayilmali() throws Exception {
        // Çalışan saati işletme saatini aşamaz (M9): işletme de gece yarısına kadar açık olmalı
        business.setWorkEndTime(AvailabilityService.MIDNIGHT);
        staff.setWorkEndTime(AvailabilityService.MIDNIGHT); // 23:59

        Optional<AvailabilityService.Window> window = service.workingWindow(staff, TEST_DATE);

        assertThat(window).isPresent();
        // 23:59 -> ertesi gün 00:00 (gece yarısı)
        assertThat(window.get().close()).isEqualTo(TEST_DATE.plusDays(1).atStartOfDay());
    }

    // ==================== freeSlots TESTLERİ ====================

    @Test
    void freeSlots_bosGunde_30dkAdimlaMesaiBasindanSonSaateKadarDonmeli() throws Exception {
        // 10:00-18:00 arası, 30 dk adım, 60 dk süre -> son slot 17:00 (17:00-18:00)
        when(appointmentRepository.findOverlapping(anyLong(), any(), any(), any())).thenReturn(Collections.emptyList());
        when(timeBlockRepository.findOverlapping(anyLong(), any(), any())).thenReturn(Collections.emptyList());

        List<LocalTime> slots = service.freeSlots(staff, TEST_DATE, 60, null);

        assertThat(slots).containsExactly(
                LocalTime.of(10, 0),
                LocalTime.of(10, 30),
                LocalTime.of(11, 0),
                LocalTime.of(11, 30),
                LocalTime.of(12, 0),
                LocalTime.of(12, 30),
                LocalTime.of(13, 0),
                LocalTime.of(13, 30),
                LocalTime.of(14, 0),
                LocalTime.of(14, 30),
                LocalTime.of(15, 0),
                LocalTime.of(15, 30),
                LocalTime.of(16, 0),
                LocalTime.of(16, 30),
                LocalTime.of(17, 0)
        );
    }

    @Test
    void freeSlots_onayliRandevuCakisanSlotlariDusmeli_pendingKapatmamali() throws Exception {
        // 10:00-11:00 CONFIRMED randevusu var -> 10:00 ve 10:30 slotları düşmeli
        // 11:00-12:00 PENDING randevusu var -> slotları KAPATMAMALI
        Appointment confirmed = new Appointment();
        confirmed.setId(100L);
        confirmed.setStaff(staff);
        confirmed.setStartTime(TEST_DATE.atTime(10, 0));
        confirmed.setEndTime(TEST_DATE.atTime(11, 0));
        confirmed.setStatus(AppointmentStatus.CONFIRMED);

        Appointment pending = new Appointment();
        pending.setId(101L);
        pending.setStaff(staff);
        pending.setStartTime(TEST_DATE.atTime(11, 0));
        pending.setEndTime(TEST_DATE.atTime(12, 0));
        pending.setStatus(AppointmentStatus.PENDING);

        when(appointmentRepository.findOverlapping(eq(10L), any(), any(), eq(AppointmentStatus.BLOCKING)))
                .thenReturn(List.of(confirmed)); // Sadece BLOCKING statüler gelir
        when(timeBlockRepository.findOverlapping(anyLong(), any(), any())).thenReturn(Collections.emptyList());

        List<LocalTime> slots = service.freeSlots(staff, TEST_DATE, 60, null);

        // 10:00 ve 10:30 düşmeli; 11:00 başlayabilmeli: sınırı eşit aralıklar çakışmaz, PENDING de bloklamaz
        assertThat(slots).doesNotContain(LocalTime.of(10, 0), LocalTime.of(10, 30));
        assertThat(slots).contains(LocalTime.of(11, 0), LocalTime.of(11, 30));
    }

    @Test
    void freeSlots_timeBlockAraligi_slotlariDusmeli() throws Exception {
        // 13:00-14:30 arası TimeBlock var -> 13:00, 13:30, 14:00 slotları düşmeli (60 dk süre için)
        TimeBlock block = new TimeBlock();
        block.setId(1L);
        block.setStaff(staff);
        block.setStartTime(TEST_DATE.atTime(13, 0));
        block.setEndTime(TEST_DATE.atTime(14, 30));

        when(appointmentRepository.findOverlapping(anyLong(), any(), any(), any())).thenReturn(Collections.emptyList());
        when(timeBlockRepository.findOverlapping(eq(10L), any(), any())).thenReturn(List.of(block));

        List<LocalTime> slots = service.freeSlots(staff, TEST_DATE, 60, null);

        // 12:30-13:30 de bloğun başına biniyor; 12:00 ve 14:30 serbest
        assertThat(slots).doesNotContain(LocalTime.of(12, 30), LocalTime.of(13, 0), LocalTime.of(13, 30), LocalTime.of(14, 0));
        assertThat(slots).contains(LocalTime.of(12, 0), LocalTime.of(14, 30));
    }

    @Test
    void freeSlots_excludeAppointmentId_verilince_oRandevuCakismaSayilmaz() throws Exception {
        // 10:00-11:00 CONFIRMED randevusu var ama excludeAppointmentId=100 verildi -> slotlar açılmalı
        Appointment confirmed = new Appointment();
        confirmed.setId(100L);
        confirmed.setStaff(staff);
        confirmed.setStartTime(TEST_DATE.atTime(10, 0));
        confirmed.setEndTime(TEST_DATE.atTime(11, 0));
        confirmed.setStatus(AppointmentStatus.CONFIRMED);

        when(appointmentRepository.findOverlapping(eq(10L), any(), any(), eq(AppointmentStatus.BLOCKING)))
                .thenReturn(List.of(confirmed));
        when(timeBlockRepository.findOverlapping(anyLong(), any(), any())).thenReturn(Collections.emptyList());

        List<LocalTime> slots = service.freeSlots(staff, TEST_DATE, 60, 100L);

        // exclude edildiği için 10:00 ve 10:30 slotları da gelmeli
        assertThat(slots).contains(LocalTime.of(10, 0), LocalTime.of(10, 30));
    }

    @Test
    void freeSlots_gecmisZamanSlotlari_hariçTutulmali() throws Exception {
        // clock = 08:00, mesai 10:00 başlıyor -> hepsi gelecek
        // clock'ı 11:00 yaparsak 10:00 ve 10:30 geçmişte kalmalı
        when(clock.instant()).thenReturn(TEST_DATE.atTime(11, 0).atZone(ZoneId.systemDefault()).toInstant());

        when(appointmentRepository.findOverlapping(anyLong(), any(), any(), any())).thenReturn(Collections.emptyList());
        when(timeBlockRepository.findOverlapping(anyLong(), any(), any())).thenReturn(Collections.emptyList());

        List<LocalTime> slots = service.freeSlots(staff, TEST_DATE, 60, null);

        assertThat(slots).doesNotContain(LocalTime.of(10, 0), LocalTime.of(10, 30));
        assertThat(slots).contains(LocalTime.of(11, 0));
    }

    // ==================== isFree TESTLERİ ====================

    @Test
    void isFree_1dkUstUsteBinince_cakismaYapar() throws Exception {
        // Mevcut randevu: 10:00-11:00
        // Yeni istek: 10:59-11:59 -> 1 dk çakışma var
        Appointment existing = new Appointment();
        existing.setId(1L);
        existing.setStaff(staff);
        existing.setStartTime(TEST_DATE.atTime(10, 0));
        existing.setEndTime(TEST_DATE.atTime(11, 0));
        existing.setStatus(AppointmentStatus.CONFIRMED);

        when(appointmentRepository.findOverlapping(eq(10L), any(), any(), eq(AppointmentStatus.BLOCKING)))
                .thenReturn(List.of(existing));
        when(timeBlockRepository.findOverlapping(anyLong(), any(), any())).thenReturn(Collections.emptyList());

        boolean free = service.isFree(staff,
                TEST_DATE.atTime(10, 59),
                TEST_DATE.atTime(11, 59),
                null);

        assertThat(free).isFalse();
    }

    @Test
    void isFree_mesaiDisinaTasiyorsa_falseDonmeli() throws Exception {
        // Mesai: 10:00-18:00
        // İstek: 09:00-10:00 (açılıştan önce)
        when(appointmentRepository.findOverlapping(anyLong(), any(), any(), any())).thenReturn(Collections.emptyList());
        when(timeBlockRepository.findOverlapping(anyLong(), any(), any())).thenReturn(Collections.emptyList());

        boolean free = service.isFree(staff,
                TEST_DATE.atTime(9, 0),
                TEST_DATE.atTime(10, 0),
                null);

        assertThat(free).isFalse();
    }

    @Test
    void isFree_kapanisSonrasiTasiyorsa_falseDonmeli() throws Exception {
        // Mesai: 10:00-18:00
        // İstek: 18:00-19:00 (kapanıştan sonra)
        when(appointmentRepository.findOverlapping(anyLong(), any(), any(), any())).thenReturn(Collections.emptyList());
        when(timeBlockRepository.findOverlapping(anyLong(), any(), any())).thenReturn(Collections.emptyList());

        boolean free = service.isFree(staff,
                TEST_DATE.atTime(18, 0),
                TEST_DATE.atTime(19, 0),
                null);

        assertThat(free).isFalse();
    }

    @Test
    void isFreeIgnoringWorkingWindow_mesaiDisindaOlsaBile_cakismaYoksaTrueDonmeli() throws Exception {
        // Mesai: 10:00-18:00
        // İstek: 09:00-10:00 (mesai dışı) AMA çakışan randevu yok
        when(appointmentRepository.findOverlapping(anyLong(), any(), any(), any())).thenReturn(Collections.emptyList());
        when(timeBlockRepository.findOverlapping(anyLong(), any(), any())).thenReturn(Collections.emptyList());

        boolean free = service.isFreeIgnoringWorkingWindow(staff,
                TEST_DATE.atTime(9, 0),
                TEST_DATE.atTime(10, 0),
                null);

        assertThat(free).isTrue();
    }

    @Test
    void isFreeIgnoringWorkingWindow_cakisanRandevuVarsa_falseDonmeli() throws Exception {
        // Mesai dışı ama çakışan randevu var
        Appointment existing = new Appointment();
        existing.setId(1L);
        existing.setStaff(staff);
        existing.setStartTime(TEST_DATE.atTime(9, 0));
        existing.setEndTime(TEST_DATE.atTime(10, 0));
        existing.setStatus(AppointmentStatus.CONFIRMED);

        when(appointmentRepository.findOverlapping(eq(10L), any(), any(), eq(AppointmentStatus.BLOCKING)))
                .thenReturn(List.of(existing));
        when(timeBlockRepository.findOverlapping(anyLong(), any(), any())).thenReturn(Collections.emptyList());

        boolean free = service.isFreeIgnoringWorkingWindow(staff,
                TEST_DATE.atTime(9, 0),
                TEST_DATE.atTime(10, 0),
                null);

        assertThat(free).isFalse();
    }

    @Test
    void isFree_excludeAppointmentId_ileKendiRandevusuCakismaSayilmaz() throws Exception {
        // Kendi randevusu: 10:00-11:00 (ID=100)
        // Aynı saate taşıma isteği -> excludeAppointmentId=100 verince true dönmeli
        Appointment existing = new Appointment();
        existing.setId(100L);
        existing.setStaff(staff);
        existing.setStartTime(TEST_DATE.atTime(10, 0));
        existing.setEndTime(TEST_DATE.atTime(11, 0));
        existing.setStatus(AppointmentStatus.CONFIRMED);

        when(appointmentRepository.findOverlapping(eq(10L), any(), any(), eq(AppointmentStatus.BLOCKING)))
                .thenReturn(List.of(existing));
        when(timeBlockRepository.findOverlapping(anyLong(), any(), any())).thenReturn(Collections.emptyList());

        boolean free = service.isFree(staff,
                TEST_DATE.atTime(10, 0),
                TEST_DATE.atTime(11, 0),
                100L);

        assertThat(free).isTrue();
    }

    @Test
    void isFree_kapaliGunde_falseDonmeli() throws Exception {
        // Pazar (7) kapalı gün
        LocalDate pazar = LocalDate.of(2025, 1, 19);

        when(appointmentRepository.findOverlapping(anyLong(), any(), any(), any())).thenReturn(Collections.emptyList());
        when(timeBlockRepository.findOverlapping(anyLong(), any(), any())).thenReturn(Collections.emptyList());

        boolean free = service.isFree(staff,
                pazar.atTime(10, 0),
                pazar.atTime(11, 0),
                null);

        assertThat(free).isFalse();
    }

    // ==================== bookedMinutes TESTLERİ ====================

    @Test
    void bookedMinutes_pencereIcindekiRandevuDakikalariniToplar_pencereDisiniSaymaz() throws Exception {
        // Pencere: 10:00-18:00 (480 dk)
        // Randevu 1: 09:00-10:30 -> pencere içinde 30 dk (10:00-10:30)
        // Randevu 2: 10:30-12:00 -> pencere içinde 90 dk
        // Randevu 3: 17:30-19:00 -> pencere içinde 30 dk (17:30-18:00)
        // Randevu 4: 12:00-13:00 -> pencere içinde 60 dk
        // Toplam: 30+90+30+60 = 210 dk
        Appointment a1 = new Appointment();
        a1.setId(1L);
        a1.setStaff(staff);
        a1.setStartTime(TEST_DATE.atTime(9, 0));
        a1.setEndTime(TEST_DATE.atTime(10, 30));
        a1.setStatus(AppointmentStatus.CONFIRMED);

        Appointment a2 = new Appointment();
        a2.setId(2L);
        a2.setStaff(staff);
        a2.setStartTime(TEST_DATE.atTime(10, 30));
        a2.setEndTime(TEST_DATE.atTime(12, 0));
        a2.setStatus(AppointmentStatus.CONFIRMED);

        Appointment a3 = new Appointment();
        a3.setId(3L);
        a3.setStaff(staff);
        a3.setStartTime(TEST_DATE.atTime(17, 30));
        a3.setEndTime(TEST_DATE.atTime(19, 0));
        a3.setStatus(AppointmentStatus.CONFIRMED);

        Appointment a4 = new Appointment();
        a4.setId(4L);
        a4.setStaff(staff);
        a4.setStartTime(TEST_DATE.atTime(12, 0));
        a4.setEndTime(TEST_DATE.atTime(13, 0));
        a4.setStatus(AppointmentStatus.CONFIRMED);

        AvailabilityService.Window window = new AvailabilityService.Window(
                TEST_DATE.atTime(10, 0),
                TEST_DATE.atTime(18, 0)
        );

        when(appointmentRepository.findOverlapping(eq(10L), eq(window.open()), eq(window.close()), eq(AppointmentStatus.BLOCKING)))
                .thenReturn(List.of(a1, a2, a3, a4));

        long minutes = service.bookedMinutes(staff, window);

        assertThat(minutes).isEqualTo(210L);
    }

    @Test
    void bookedMinutes_sadeceBlockingStatuleriSayilir_pendingSayilmaz() throws Exception {
        Appointment confirmed = new Appointment();
        confirmed.setId(1L);
        confirmed.setStaff(staff);
        confirmed.setStartTime(TEST_DATE.atTime(10, 0));
        confirmed.setEndTime(TEST_DATE.atTime(11, 0));
        confirmed.setStatus(AppointmentStatus.CONFIRMED);

        Appointment pending = new Appointment();
        pending.setId(2L);
        pending.setStaff(staff);
        pending.setStartTime(TEST_DATE.atTime(11, 0));
        pending.setEndTime(TEST_DATE.atTime(12, 0));
        pending.setStatus(AppointmentStatus.PENDING);

        AvailabilityService.Window window = new AvailabilityService.Window(
                TEST_DATE.atTime(10, 0),
                TEST_DATE.atTime(12, 0)
        );

        // Repository BLOCKING statüleriyle çağrılır, PENDING gelmez
        when(appointmentRepository.findOverlapping(eq(10L), eq(window.open()), eq(window.close()), eq(AppointmentStatus.BLOCKING)))
                .thenReturn(List.of(confirmed));

        long minutes = service.bookedMinutes(staff, window);

        assertThat(minutes).isEqualTo(60L); // Sadece confirmed 60 dk
    }

    // ==================== M9: çalışan saati işletme saatini aşamaz ====================

    @Test
    void workingWindow_calisanSaatiIsletmeSaatiniAsarsaKirpilir() throws Exception {
        // İşletme 09:00-19:00; çalışan 07:00-22:00 kaydedilmiş (işletme saati sonradan daraltılmış olabilir)
        staff.setWorkStartTime(LocalTime.of(7, 0));
        staff.setWorkEndTime(LocalTime.of(22, 0));

        Optional<AvailabilityService.Window> window = service.workingWindow(staff, TEST_DATE);

        assertThat(window).isPresent();
        assertThat(window.get().open()).isEqualTo(TEST_DATE.atTime(BUSINESS_OPEN));
        assertThat(window.get().close()).isEqualTo(TEST_DATE.atTime(BUSINESS_CLOSE));
    }

    @Test
    void workingWindow_calisanSaatiTamamenIsletmeSaatiDisindaysaBos() throws Exception {
        staff.setWorkStartTime(LocalTime.of(20, 0));
        staff.setWorkEndTime(LocalTime.of(22, 0));

        assertThat(service.workingWindow(staff, TEST_DATE)).isEmpty();
    }

    @Test
    void workingWindow_calisanSaatiIsletmeSaatiIcindeyseAynenKullanilir() throws Exception {
        // Kurulumdaki 10:00-18:00, işletme 09:00-19:00 içinde
        Optional<AvailabilityService.Window> window = service.workingWindow(staff, TEST_DATE);

        assertThat(window.get().open()).isEqualTo(TEST_DATE.atTime(STAFF_OPEN));
        assertThat(window.get().close()).isEqualTo(TEST_DATE.atTime(STAFF_CLOSE));
    }
}
