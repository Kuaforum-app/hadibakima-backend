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
     * <p><b>Nerede kullanılır:</b> yalnız {@code createManual} — berberin dükkâna gelmiş müşteriyi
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

        // Her çalışan için aralık başında TEK sefer busy intervals çek
        Map<Staff, List<Busy>> staffBusyMap = new IdentityHashMap<>();
        for (Staff staff : staffList) {
            List<Busy> busy = busyIntervals(staff, rangeStart, rangeEnd, null);
            staffBusyMap.put(staff, busy);
        }

        // Her gün için birleşim kümesi hesapla
        for (int i = 0; i < days; i++) {
            LocalDate date = from.plusDays(i);
            Set<LocalTime> unionSlots = new LinkedHashSet<>();

            for (Staff staff : staffList) {
                Optional<Window> windowOpt = workingWindow(staff, date);
                if (windowOpt.isEmpty()) continue;

                Window window = windowOpt.get();
                List<Busy> busy = staffBusyMap.get(staff);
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
