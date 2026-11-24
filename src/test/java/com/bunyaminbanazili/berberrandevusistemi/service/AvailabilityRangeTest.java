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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AvailabilityRangeTest {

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
    private Staff staff1;
    private Staff staff2;

    private static final LocalDate FROM_DATE = LocalDate.of(2025, 1, 15); // Çarşamba
    private static final LocalTime BUSINESS_OPEN = LocalTime.of(9, 0);
    private static final LocalTime BUSINESS_CLOSE = LocalTime.of(19, 0);
    private static final LocalTime STAFF1_OPEN = LocalTime.of(10, 0);
    private static final LocalTime STAFF1_CLOSE = LocalTime.of(18, 0);
    private static final LocalTime STAFF2_OPEN = LocalTime.of(9, 0);
    private static final LocalTime STAFF2_CLOSE = LocalTime.of(17, 0);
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

        staff1 = new Staff();
        staff1.setId(10L);
        staff1.setBusiness(business);
        staff1.setWorkStartTime(STAFF1_OPEN);
        staff1.setWorkEndTime(STAFF1_CLOSE);
        staff1.setOffDays(Set.of(1)); // Pazartesi izinli
        staff1.setActive(true);

        staff2 = new Staff();
        staff2.setId(20L);
        staff2.setBusiness(business);
        staff2.setWorkStartTime(STAFF2_OPEN);
        staff2.setWorkEndTime(STAFF2_CLOSE);
        staff2.setOffDays(Set.of()); // İzin günü yok
        staff2.setActive(true);
    }

    // ==================== TEST 1: 3 günlük aralık, tek çalışan, freeSlots ile tutarlılık ====================

    @Test
    void freeSlotCountsByDay_tekCalisan_ucGun_freeSlotsIleAyniSayilariDonmeli() throws Exception {
        // 3 gün: 15, 16, 17 Ocak (Çar, Per, Cum)
        // Çalışan 1: 10:00-18:00, 30 dk adım, 60 dk süre -> 15 slot/gün (10:00-17:00)
        when(appointmentRepository.findOverlappingForStaff(anyCollection(), any(), any(), any())).thenReturn(Collections.emptyList());
        when(timeBlockRepository.findOverlappingForStaff(anyCollection(), any(), any())).thenReturn(Collections.emptyList());

        Map<LocalDate, Integer> counts = service.freeSlotCountsByDay(List.of(staff1), FROM_DATE, 3, 60);

        assertThat(counts).hasSize(3);
        assertThat(counts.get(FROM_DATE)).isEqualTo(15);
        assertThat(counts.get(FROM_DATE.plusDays(1))).isEqualTo(15);
        assertThat(counts.get(FROM_DATE.plusDays(2))).isEqualTo(15);

        // freeSlots ile birebir karşılaştır
        for (int i = 0; i < 3; i++) {
            LocalDate d = FROM_DATE.plusDays(i);
            List<LocalTime> slots = service.freeSlots(staff1, d, 60, null);
            assertThat(counts.get(d)).isEqualTo(slots.size());
        }
    }

    // ==================== TEST 2: İki çalışan aynı saatte boşsa saat bir kez sayılır ====================

    @Test
    void freeSlotCountsByDay_ikiCalisan_ayniSaatBirKezSayilmali_farkliSaatlerdeToplanmali() throws Exception {
        // staff1 10:00-18:00 -> 10:00..17:00 (15), staff2 09:00-17:00 -> 09:00..16:00 (15)
        // Ortak 10:00..16:00 (13) bir kez sayılır; birleşim 09:00..17:00 = 17
        when(appointmentRepository.findOverlappingForStaff(anyCollection(), any(), any(), any())).thenReturn(Collections.emptyList());
        when(timeBlockRepository.findOverlappingForStaff(anyCollection(), any(), any())).thenReturn(Collections.emptyList());

        Map<LocalDate, Integer> counts = service.freeSlotCountsByDay(List.of(staff1, staff2), FROM_DATE, 1, 60);

        assertThat(counts).hasSize(1);
        assertThat(counts.get(FROM_DATE)).isEqualTo(17);

        // Detaylı doğrulama: freeSlots birleşimi
        List<LocalTime> slots1 = service.freeSlots(staff1, FROM_DATE, 60, null);
        List<LocalTime> slots2 = service.freeSlots(staff2, FROM_DATE, 60, null);
        Set<LocalTime> union = new LinkedHashSet<>();
        union.addAll(slots1);
        union.addAll(slots2);
        assertThat(counts.get(FROM_DATE)).isEqualTo(union.size());
    }

    // ==================== TEST 3: Kapalı gün 0 döner ama anahtar olarak var ====================

    @Test
    void freeSlotCountsByDay_kapaliGun_anahtarVarDegerSifir() throws Exception {
        // 19 Ocak Pazar (işletme kapalı), 20 Ocak Pazartesi (staff1 izinli)
        LocalDate pazar = LocalDate.of(2025, 1, 19);
        LocalDate pazartesi = LocalDate.of(2025, 1, 20);

        when(appointmentRepository.findOverlappingForStaff(anyCollection(), any(), any(), any())).thenReturn(Collections.emptyList());
        when(timeBlockRepository.findOverlappingForStaff(anyCollection(), any(), any())).thenReturn(Collections.emptyList());

        Map<LocalDate, Integer> counts = service.freeSlotCountsByDay(List.of(staff1), pazar, 2, 60);

        assertThat(counts).hasSize(2);
        assertThat(counts.get(pazar)).isEqualTo(0);
        assertThat(counts.get(pazartesi)).isEqualTo(0);
        assertThat(counts.keySet()).containsExactly(pazar, pazartesi);
    }

    // ==================== TEST 4: Onaylı randevu ve TimeBlock ilgili günün sayısını düşürür, diğer günleri etkilemez ====================

    @Test
    void freeSlotCountsByDay_onayliRandevuVeTimeBlock_sadeceIlgiliGunuEtkiler() throws Exception {
        // Tek çalışan (staff1, 10:00..17:00 = 15 başlangıç, 60 dk) ki düşüş görünsün
        // 15 Ocak 10:00-11:00 CONFIRMED -> 10:00, 10:30 düşer -> 13
        // 16 Ocak 13:00-14:30 kapatma -> 12:30, 13:00, 13:30, 14:00 düşer -> 11
        // 17 Ocak boş -> 15
        Appointment confirmed = new Appointment();
        confirmed.setId(100L);
        confirmed.setStaff(staff1);
        confirmed.setStartTime(FROM_DATE.atTime(10, 0));
        confirmed.setEndTime(FROM_DATE.atTime(11, 0));
        confirmed.setStatus(AppointmentStatus.CONFIRMED);

        TimeBlock block = new TimeBlock();
        block.setId(1L);
        block.setStaff(staff1);
        block.setStartTime(FROM_DATE.plusDays(1).atTime(13, 0));
        block.setEndTime(FROM_DATE.plusDays(1).atTime(14, 30));

        when(appointmentRepository.findOverlappingForStaff(anyCollection(), any(), any(), eq(AppointmentStatus.BLOCKING)))
                .thenReturn(List.of(confirmed));
        when(timeBlockRepository.findOverlappingForStaff(anyCollection(), any(), any())).thenReturn(List.of(block));

        Map<LocalDate, Integer> counts = service.freeSlotCountsByDay(List.of(staff1), FROM_DATE, 3, 60);

        assertThat(counts.get(FROM_DATE)).isEqualTo(13);
        assertThat(counts.get(FROM_DATE.plusDays(1))).isEqualTo(11);
        assertThat(counts.get(FROM_DATE.plusDays(2))).isEqualTo(15);
    }

    // ==================== TEST 5: Çalışan başına findOverlapping TAM 1 kez çağrılır (14 gün olsa bile) ====================

    @Test
    void freeSlotCountsByDay_tumCalisanlarIcinTekTopluSorgu() throws Exception {
        // 14 günlük aralık
        when(appointmentRepository.findOverlappingForStaff(anyCollection(), any(), any(), any())).thenReturn(Collections.emptyList());
        when(timeBlockRepository.findOverlappingForStaff(anyCollection(), any(), any())).thenReturn(Collections.emptyList());

        service.freeSlotCountsByDay(List.of(staff1, staff2), FROM_DATE, 14, 60);

        // İki çalışan için appointmentRepository.findOverlappingForStaff TEK sefer, timeBlockRepository.findOverlappingForStaff TEK sefer
        verify(appointmentRepository, times(1)).findOverlappingForStaff(anyCollection(), any(), any(), eq(AppointmentStatus.BLOCKING));
        verify(timeBlockRepository, times(1)).findOverlappingForStaff(anyCollection(), any(), any());
        // Eski per-staff metot asla çağrılmamalı
        verify(appointmentRepository, never()).findOverlapping(anyLong(), any(), any(), any());
    }

    // ==================== TEST 6: Boş çalışan listesi -> tüm günler 0 ====================

    @Test
    void freeSlotCountsByDay_bosCalisanListesi_tumGunlerSifir() throws Exception {
        Map<LocalDate, Integer> counts = service.freeSlotCountsByDay(Collections.emptyList(), FROM_DATE, 5, 60);

        assertThat(counts).hasSize(5);
        for (int i = 0; i < 5; i++) {
            assertThat(counts.get(FROM_DATE.plusDays(i))).isEqualTo(0);
        }
    }

    // ==================== EK TEST: Null çalışan listesi -> tüm günler 0 ====================

    @Test
    void freeSlotCountsByDay_nullCalisanListesi_tumGunlerSifir() throws Exception {
        Map<LocalDate, Integer> counts = service.freeSlotCountsByDay(null, FROM_DATE, 3, 60);

        assertThat(counts).hasSize(3);
        for (int i = 0; i < 3; i++) {
            assertThat(counts.get(FROM_DATE.plusDays(i))).isEqualTo(0);
        }
    }

    // ==================== EK TEST: Gün sayısı 0 veya negatif -> boş map ====================

    @Test
    void freeSlotCountsByDay_sifirGun_bosMapDonmeli() throws Exception {
        Map<LocalDate, Integer> counts = service.freeSlotCountsByDay(List.of(staff1), FROM_DATE, 0, 60);
        assertThat(counts).isEmpty();
    }

    @Test
    void freeSlotCountsByDay_negatifGun_bosMapDonmeli() throws Exception {
        Map<LocalDate, Integer> counts = service.freeSlotCountsByDay(List.of(staff1), FROM_DATE, -5, 60);
        assertThat(counts).isEmpty();
    }

    // ==================== EK TEST: Geçmiş saatler atlanır (clock ile) ====================

    @Test
    void freeSlotCountsByDay_gecmisSaatiAtlar_clockIle() throws Exception {
        // Clock'ı 11:00 yap -> 10:00 ve 10:30 geçmişte
        when(clock.instant()).thenReturn(FROM_DATE.atTime(11, 0).atZone(ZoneId.systemDefault()).toInstant());
        when(appointmentRepository.findOverlappingForStaff(anyCollection(), any(), any(), any())).thenReturn(Collections.emptyList());
        when(timeBlockRepository.findOverlappingForStaff(anyCollection(), any(), any())).thenReturn(Collections.emptyList());

        Map<LocalDate, Integer> counts = service.freeSlotCountsByDay(List.of(staff1), FROM_DATE, 1, 60);

        // Normalde 15 slot, 10:00 ve 10:30 atlandığı için 13 kalmalı
        assertThat(counts.get(FROM_DATE)).isEqualTo(13);
    }

    // ==================== EK TEST: PENDING randevu slotu kapatmaz ====================

    @Test
    void freeSlotCountsByDay_pendingRandevu_slotKapatmaz() throws Exception {
        Appointment pending = new Appointment();
        pending.setId(101L);
        pending.setStaff(staff1);
        pending.setStartTime(FROM_DATE.atTime(10, 0));
        pending.setEndTime(FROM_DATE.atTime(11, 0));
        pending.setStatus(AppointmentStatus.PENDING);

        // Repository BLOCKING statüleriyle çağrılır, PENDING gelmez
        when(appointmentRepository.findOverlappingForStaff(anyCollection(), any(), any(), eq(AppointmentStatus.BLOCKING)))
                .thenReturn(Collections.emptyList());
        when(timeBlockRepository.findOverlappingForStaff(anyCollection(), any(), any())).thenReturn(Collections.emptyList());

        Map<LocalDate, Integer> counts = service.freeSlotCountsByDay(List.of(staff1), FROM_DATE, 1, 60);

        // PENDING bloklamaz -> 15 slot
        assertThat(counts.get(FROM_DATE)).isEqualTo(15);
    }
}
