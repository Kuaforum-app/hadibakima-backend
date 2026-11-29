package com.bunyaminbanazili.berberrandevusistemi.controller;

import com.bunyaminbanazili.berberrandevusistemi.entity.NotificationLog;
import com.bunyaminbanazili.berberrandevusistemi.repository.NotificationLogRepository;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** İşletmeye giden bildirimlerin günlük kaydı. Sahip işletmenin tümünü, çalışan yalnız kendisininkileri görür. */
@RestController
@RequestMapping("/api/panel/notifications")
public class NotificationLogController {

    public record NotificationResponse(Long id, String type, String title, String body,
                                       Long appointmentId, Long staffId, LocalDateTime createdAt) {
    }

    private final NotificationLogRepository logs;
    private final Clock clock;

    public NotificationLogController(NotificationLogRepository logs, Clock clock) {
        this.logs = logs;
        this.clock = clock;
    }

    /** {@code ?date=2026-11-30} (boşsa bugün). */
    @GetMapping
    @Transactional(readOnly = true)
    public List<NotificationResponse> day(@AuthenticationPrincipal CustomUserDetails user,
                                          @RequestParam(required = false)
                                          @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        LocalDate d = date != null ? date : LocalDate.now(clock);
        Long staffFilter = user.isOwner() ? null : user.getStaffId();
        return logs.findForDay(user.getBusinessId(), staffFilter, d.atStartOfDay(), d.plusDays(1).atStartOfDay())
                .stream().map(NotificationLogController::toResponse).toList();
    }

    private static NotificationResponse toResponse(NotificationLog n) {
        return new NotificationResponse(n.getId(), n.getType(), n.getTitle(), n.getBody(),
                n.getAppointmentId(), n.getStaffId(), n.getCreatedAt());
    }
}
