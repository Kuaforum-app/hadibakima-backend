package com.bunyaminbanazili.berberrandevusistemi.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Yönetim tablosunun özet kartları. Flutter'da üstte kartlar ("Bugün 8 randevu", "Bu hafta 4.250 TL, %12 ↑"),
 * altında günün zaman çizelgesi için kullanılır.
 */
public record DashboardResponse(
        LocalDate date,
        /** Günün iptal edilmemiş randevu sayısı. */
        long todayCount,
        long completedToday,
        /** Henüz başlamamış aktif randevular. */
        long remainingToday,
        /** Onay bekleyen (PENDING) tüm gelecek randevular. */
        long pendingCount,
        AppointmentResponse nextAppointment,
        /** Tamamlanan randevulardan bugünkü ciro. */
        BigDecimal todayRevenue,
        /** Bugün tamamlanan + bekleyen randevular gerçekleşirse ulaşılacak ciro. */
        BigDecimal expectedTodayRevenue,
        /** Pazartesi'den bugüne tamamlanan ciro. */
        BigDecimal weekRevenue,
        /** Geçen hafta aynı süredeki ciro (Pazartesi -> aynı gün). */
        BigDecimal lastWeekSamePeriodRevenue,
        /** Geçen haftaya göre değişim yüzdesi; geçen hafta 0 ise null. */
        Integer weekChangePercent,
        long weekCompletedCount,
        /** Bugünkü doluluk oranı (0-100). */
        int occupancyPercent,
        /** Bugün kalan boş 30 dk'lık aralık sayısı (yaklaşık). */
        int freeSlotsToday,
        List<AppointmentResponse> todayAppointments,
        /** Sadece işletme sahibine: berber bazında bugünün özeti. */
        List<StaffDaySummary> staffSummaries
) {
    public record StaffDaySummary(Long staffId, String fullName, String avatarUrl,
                                  long todayCount, long completedToday, BigDecimal todayRevenue,
                                  int occupancyPercent) {
    }
}
