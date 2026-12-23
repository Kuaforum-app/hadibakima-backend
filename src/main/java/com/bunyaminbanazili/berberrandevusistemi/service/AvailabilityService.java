package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.entity.TimeBlock;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus;
import com.bunyaminbanazili.berberrandevusistemi.repository.AppointmentRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.TimeBlockRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;

/** Müsaitlik hesabı: çalışma saatleri + kapalı/izinli günler + mevcut randevular + kapatılan saatler. */
@Service
public class AvailabilityService {
    /** Önerilen saati tutan durumlar: saat değişikliği istenen randevu PENDING'e düşer, önerisi yine de saati tutar. */
    private static final java.util.Set<AppointmentStatus> PROPOSAL_HOLDING =
            java.util.EnumSet.of(AppointmentStatus.PENDING, AppointmentStatus.CONFIRMED, AppointmentStatus.COMPLETED, AppointmentStatus.NO_SHOW);


    /** Kapanış 23:59 kaydedilmişse işletme gece yarısına (24:00) kadar açıktır. */
    public static final LocalTime MIDNIGHT = LocalTime.of(23, 59);

    public record Window(LocalDateTime open, LocalDateTime close) {
        public long minutes() {
            return Duration.between(open, close).toMinutes();
        }
    }

    private record Busy(LocalDateTime start, LocalDateTime end) {
    }

    private final AppointmentRepository appointmentRepository;
    private final TimeBlockRepository timeBlockRepository;
    private final AppProperties props;
    private final Clock clock;

    public AvailabilityService(AppointmentRepository appointmentRepository,
                               TimeBlockRepository timeBlockRepository,
                               AppProperties props, Clock clock) {
        this.appointmentRepository = appointmentRepository;
        this.timeBlockRepository = timeBlockRepository;
        this.props = props;
        this.clock = clock;
    }

    /** Berberin o günkü çalışma aralığı; kapalı/izinli günse boş. */
    public Optional<Window> workingWindow(Staff staff, LocalDate date) {
        Business b = staff.getBusiness();
        int dow = date.getDayOfWeek().getValue();
        if (b.getClosedDays().contains(dow) || staff.getOffDays().contains(dow)) {
            return Optional.empty();
        }
        LocalTime open = staff.getWorkStartTime() != null ? staff.getWorkStartTime() : b.getWorkStartTime();
        LocalTime close = staff.getWorkEndTime() != null ? staff.getWorkEndTime() : b.getWorkEndTime();
        // Çalışan saati işletme saatinin dışına taşamaz (M9): işletme saati sonradan daraltılırsa
        // eski çalışan saatleri burada kırpılır; dükkân kapalıyken online istek alınmaz.
        if (b.getWorkStartTime() != null && open != null && open.isBefore(b.getWorkStartTime())) open = b.getWorkStartTime();
        if (b.getWorkEndTime() != null && close != null && close.isAfter(b.getWorkEndTime())) close = b.getWorkEndTime();
        if (open == null || close == null || !close.isAfter(open)) {
            return Optional.empty();
        }
        // 23:59 = "gece yarısına kadar açık" (24:00): son randevu gece yarısında bitebilsin
        LocalDateTime closeAt = close.equals(MIDNIGHT) ? date.plusDays(1).atStartOfDay() : date.atTime(close);
        return Optional.of(new Window(date.atTime(open), closeAt));
    }

    /**
     * O gün, verilen süredeki bir hizmetin başlayabileceği boş saatler.
     *
     * @param excludeAppointmentId taşınan randevunun kendisi (yoksa null)
     */
    @Transactional(readOnly = true)
    public List<LocalTime> freeSlots(Staff staff, LocalDate date, int durationMinutes, Long excludeAppointmentId) {
        Optional<Window> window = workingWindow(staff, date);
        if (window.isEmpty()) return List.of();

        LocalDateTime open = window.get().open();
        LocalDateTime close = window.get().close();
        List<Busy> busy = busyIntervals(staff, open, close, excludeAppointmentId);
        LocalDateTime now = LocalDateTime.now(clock);
        return slotsIn(window.get(), busy, durationMinutes, now);
    }

    /**
     * Randevu bu aralığa konabilir mi? Çakışma + ÇALIŞMA SAATİ + kapalı gün kontrolü.
     *
     * <p><b>Neden çalışma saati de burada:</b> bu metot üç ayrı yoldan çağrılıyor — manuel ekleme
     * ({@code createManual}), onay ({@code approve}) ve taşıma ({@code reschedule}). Yalnız çakışmaya
     * bakıldığında berber kapalı güne (ör. Pazar) veya gece 03:00'e randevu onaylayabiliyor, müşteri de
     * linkinde "onaylandı" görüyordu. {@link #freeSlots} pencereyi zaten kontrol ediyordu; bu metot
     * etmediği için delik açıktı. Pencere kontrolü tek yerde olunca üç yol birden kapanır.
     *
     * @param excludeAppointmentId taşınan randevunun kendisi (yoksa null)
     */
    @Transactional(readOnly = true)
    public boolean isFree(Staff staff, LocalDateTime start, LocalDateTime end, Long excludeAppointmentId) {
        Optional<Window> window = workingWindow(staff, start.toLocalDate());
        if (window.isEmpty()) return false; // kapalı gün / izinli gün / tanımsız saat
        Window w = window.get();
        if (start.isBefore(w.open()) || end.isAfter(w.close())) return false; // pencere dışına taşıyor
        return busyIntervals(staff, start, end, excludeAppointmentId).isEmpty();
    }

    /**
     * Yalnız çakışmaya bakar; çalışma penceresini (açılış/kapanış, kapalı gün, izin) DENETLEMEZ.
     *
     * <p><b>Nerede kullanılır:</b> {@code createManual} ve önceden onaylanmış saatin geri verilmesi ({@code cancelProposal}, {@code declineProposal}) — berberin dükkâna gelmiş müşteriyi
     * sonradan kayda geçirmesi. Mesai bittikten sonra (ör. 21:00) ya da kapalı günde gelen müşteri
     * gerçek hayatta olur; bunu reddetmek berberin kasasını/defterini tutmasını engeller.
     *
     * <p><b>Nerede KULLANILMAZ:</b> onay ({@code approve}), taşıma ({@code reschedule}), durum geri
     * alma ({@code updateStatus→CONFIRMED}). O üç yol müşteriye "onaylandı" randevu taahhüdü verdiği için
     * pencere kontrolü orada zorunludur — {@link #isFree} kullanılmalı.
     */
    @Transactional(readOnly = true)
    public boolean isFreeIgnoringWorkingWindow(Staff staff, LocalDateTime start, LocalDateTime end, Long excludeAppointmentId) {
        return busyIntervals(staff, start, end, excludeAppointmentId).isEmpty();
    }

    /**
     * Belirli bir aralıktaki her gün için, verilen sürede başlayabilecek <b>farklı</b> boş başlangıç saatlerinin sayısını döner.
     * Birden fazla çalışan aynı saatte boşsa o saat <b>bir kez</b> sayılır.
     *
     * @param staffList     çalışan listesi (boşsa tüm günler 0 döner)
     * @param from          başlangıç tarihi (dahil)
     * @param days          kaç gün ileri (örn. 14 → from dahil 14 gün)
     * @param durationMinutes hizmet süresi (dakika)
     * @return LinkedHashMap: anahtar = tarih (from'dan itibaren days adet, sıralı), değer = o gün için birleşimdeki farklı boş saat sayısı (pencere yoksa 0)
     */
    @Transactional(readOnly = true)
    public Map<LocalDate, Integer> freeSlotCountsByDay(List<Staff> staffList, LocalDate from, int days, int durationMinutes) {
        Map<LocalDate, Integer> result = new LinkedHashMap<>();
        if (staffList == null || staffList.isEmpty() || days <= 0) {
            for (int i = 0; i < days; i++) {
                result.put(from.plusDays(i), 0);
            }
            return result;
        }

        LocalDateTime rangeStart = from.atStartOfDay();
        LocalDateTime rangeEnd = from.plusDays(days).atStartOfDay();
        LocalDateTime now = LocalDateTime.now(clock);

        // Her çalışan için aralık başında TEK sefer busy intervals çek (toplu sorgu)
        Map<Long, List<Busy>> busyByStaff = busyByStaff(staffList, rangeStart, rangeEnd);

        // Her gün için birleşim kümesi hesapla
        for (int i = 0; i < days; i++) {
            LocalDate date = from.plusDays(i);
            Set<LocalTime> unionSlots = new LinkedHashSet<>();

            for (Staff staff : staffList) {
                Optional<Window> windowOpt = workingWindow(staff, date);
                if (windowOpt.isEmpty()) continue;

                Window window = windowOpt.get();
                List<Busy> busy = busyByStaff.getOrDefault(staff.getId(), List.of());
                // Bu günün busy aralıklarını filtrele
                List<Busy> dayBusy = busy.stream()
                        .filter(b -> b.end().isAfter(window.open()) && b.start().isBefore(window.close()))
                        .toList();

                List<LocalTime> slots = slotsIn(window, dayBusy, durationMinutes, now);
                unionSlots.addAll(slots);
            }

            result.put(date, unionSlots.size());
        }

        return result;
    }

    /** O günün dolu dakikaları (doluluk oranı için). */
    @Transactional(readOnly = true)
    public long bookedMinutes(Staff staff, Window window) {
        return appointmentRepository.findOverlapping(staff.getId(), window.open(), window.close(), AppointmentStatus.BLOCKING)
                .stream()
                .mapToLong(a -> Duration.between(max(a.getStartTime(), window.open()), min(a.getEndTime(), window.close())).toMinutes())
                .sum();
    }

    /**
     * Tüm çalışanlar için tek seferde boş saatleri hesaplar (N+1 önleme).
     * Sonuç freeSlots(s, date, durationMinutes, null) ile AYNI olmalı.
     */
    @Transactional(readOnly = true)
    public Map<Long, List<LocalTime>> freeSlotsByStaff(List<Staff> staff, LocalDate date, int durationMinutes) {
        Map<Long, List<LocalTime>> result = new LinkedHashMap<>();
        if (staff == null || staff.isEmpty()) {
            return result;
        }

        LocalDateTime from = date.atStartOfDay();
        LocalDateTime to = date.plusDays(2).atStartOfDay();
        Map<Long, List<Busy>> busyByStaff = busyByStaff(staff, from, to);
        LocalDateTime now = LocalDateTime.now(clock);

        for (Staff s : staff) {
            Optional<Window> windowOpt = workingWindow(s, date);
            if (windowOpt.isEmpty()) {
                result.put(s.getId(), List.of());
                continue;
            }
            Window window = windowOpt.get();
            List<Busy> busy = busyByStaff.getOrDefault(s.getId(), List.of());
            List<LocalTime> slots = slotsIn(window, busy, durationMinutes, now);
            result.put(s.getId(), slots);
        }
        return result;
    }

    /**
     * Tüm çalışanlar için tek seferde dolu dakikaları hesaplar (N+1 önleme).
     * Sonuç bookedMinutes(s, window) ile AYNI olmalı.
     */
    @Transactional(readOnly = true)
    public Map<Long, Long> bookedMinutesByStaff(List<Staff> staff, LocalDate date) {
        Map<Long, Long> result = new HashMap<>();
        if (staff == null || staff.isEmpty()) {
            return result;
        }

        List<Long> staffIds = staff.stream().map(Staff::getId).toList();
        LocalDateTime from = date.atStartOfDay();
        LocalDateTime to = date.plusDays(2).atStartOfDay();

        List<Appointment> appointments = appointmentRepository.findOverlappingForStaff(staffIds, from, to, AppointmentStatus.BLOCKING);

        // Staff ID'ye göre grupla
        Map<Long, List<Appointment>> byStaff = new HashMap<>();
        for (Appointment a : appointments) {
            Long sid = a.getStaff().getId();
            byStaff.computeIfAbsent(sid, k -> new ArrayList<>()).add(a);
        }

        for (Staff s : staff) {
            Optional<Window> windowOpt = workingWindow(s, date);
            if (windowOpt.isEmpty()) {
                result.put(s.getId(), 0L);
                continue;
            }
            Window window = windowOpt.get();
            List<Appointment> list = byStaff.getOrDefault(s.getId(), List.of());
            long sum = list.stream()
                    .filter(a -> a.getStartTime().isBefore(window.close()) && a.getEndTime().isAfter(window.open()))
                    .mapToLong(a -> Duration.between(max(a.getStartTime(), window.open()), min(a.getEndTime(), window.close())).toMinutes())
                    .sum();
            result.put(s.getId(), sum);
        }
        return result;
    }

    /**
     * Verilen çalışan listesi için tek seferde (2 sorgu: appointment + timeblock) busy aralıklarını getirir.
     * Anahtar: staff ID, Değer: Busy listesi.
     */
    private Map<Long, List<Busy>> busyByStaff(List<Staff> staff, LocalDateTime from, LocalDateTime to) {
        Map<Long, List<Busy>> map = new HashMap<>();
        if (staff == null || staff.isEmpty()) {
            return map;
        }

        // Her staff ID için boş liste ile başlat (sırayı korumak ve eksik staff için boş liste dönmek için)
        for (Staff s : staff) {
            map.put(s.getId(), new ArrayList<>());
        }

        List<Long> staffIds = staff.stream().map(Staff::getId).toList();

        // Appointment'lar (BLOCKING statülerle)
        List<Appointment> appointments = appointmentRepository.findOverlappingForStaff(staffIds, from, to, AppointmentStatus.BLOCKING);
        for (Appointment a : appointments) {
            Long sid = a.getStaff().getId();
            map.computeIfAbsent(sid, k -> new ArrayList<>()).add(new Busy(a.getStartTime(), a.getEndTime()));
        }

        // Bekleyen öneriler (proposedStartTime dolu) da dolu sayılır
        List<Appointment> proposals = appointmentRepository.findProposalsOverlappingForStaff(staffIds, from, to, PROPOSAL_HOLDING);
        for (Appointment a : proposals) {
            Long sid = a.getProposedStaff().getId();
            map.computeIfAbsent(sid, k -> new ArrayList<>()).add(new Busy(a.getProposedStartTime(), a.getProposedEndTime()));
        }

        // TimeBlock'lar
        List<TimeBlock> timeBlocks = timeBlockRepository.findOverlappingForStaff(staffIds, from, to);
        for (TimeBlock t : timeBlocks) {
            Long sid = t.getStaff().getId();
            map.computeIfAbsent(sid, k -> new ArrayList<>()).add(new Busy(t.getStartTime(), t.getEndTime()));
        }

        return map;
    }

    /**
     * Verilen pencere ve dolu aralıklar için, verilen sürede başlayabilecek boş saatleri hesaplar.
     * Geçmiş saatler atlanır, adım max(5, props.slotMinutes()), süre kapanışı aşmaz, PENDING saati kapatmaz.
     */
    private List<LocalTime> slotsIn(Window window, List<Busy> busy, int durationMinutes, LocalDateTime now) {
        LocalDateTime open = window.open();
        LocalDateTime close = window.close();
        int step = Math.max(5, props.slotMinutes());

        List<LocalTime> result = new ArrayList<>();
        for (LocalDateTime cursor = open; !cursor.plusMinutes(durationMinutes).isAfter(close); cursor = cursor.plusMinutes(step)) {
            if (cursor.isBefore(now)) continue;
            final LocalDateTime start = cursor;
            final LocalDateTime end = cursor.plusMinutes(durationMinutes);
            if (busy.stream().noneMatch(b -> overlaps(b.start(), b.end(), start, end))) {
                result.add(start.toLocalTime());
            }
        }
        return result;
    }

    private List<Busy> busyIntervals(Staff staff, LocalDateTime from, LocalDateTime to, Long excludeAppointmentId) {
        List<Busy> busy = new ArrayList<>();
        for (Appointment a : appointmentRepository.findOverlapping(staff.getId(), from, to, AppointmentStatus.BLOCKING)) {
            if (!Objects.equals(a.getId(), excludeAppointmentId)) {
                busy.add(new Busy(a.getStartTime(), a.getEndTime()));
            }
        }
        // Bekleyen öneriler de dolu sayılır (excludeAppointmentId'nin önerisi de hariç tutulur)
        for (Appointment a : appointmentRepository.findProposalsOverlapping(staff.getId(), from, to, PROPOSAL_HOLDING)) {
            if (!Objects.equals(a.getId(), excludeAppointmentId)) {
                busy.add(new Busy(a.getProposedStartTime(), a.getProposedEndTime()));
            }
        }
        for (TimeBlock t : timeBlockRepository.findOverlapping(staff.getId(), from, to)) {
            busy.add(new Busy(t.getStartTime(), t.getEndTime()));
        }
        return busy;
    }

    private static boolean overlaps(LocalDateTime aStart, LocalDateTime aEnd, LocalDateTime bStart, LocalDateTime bEnd) {
        return aStart.isBefore(bEnd) && aEnd.isAfter(bStart);
    }

    private static LocalDateTime max(LocalDateTime a, LocalDateTime b) {
        return a.isAfter(b) ? a : b;
    }

    private static LocalDateTime min(LocalDateTime a, LocalDateTime b) {
        return a.isBefore(b) ? a : b;
    }
}
