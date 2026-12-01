package com.bunyaminbanazili.berberrandevusistemi.controller;

import com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException;
import com.bunyaminbanazili.berberrandevusistemi.notification.NotificationFeedService;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Uygulamadaki "Bildirimler" ekranı. Sahip işletmenin tümünü, çalışan yalnız kendisininkileri görür. */
@RestController
@RequestMapping("/api/panel/notifications")
public class NotificationLogController {

    private final NotificationFeedService feed;

    public NotificationLogController(NotificationFeedService feed) {
        this.feed = feed;
    }

    /**
     * Bildirim beslemesi.
     * <ul>
     *   <li>{@code ?date=2026-11-30} (boşsa bugün) → günlük liste (eski davranış).</li>
     *   <li>{@code ?state=ACTION&days=7} → bekleyen işler (son N gün, varsayılan 7).</li>
     *   <li>{@code ?history=true&days=30&before=...&limit=50} → geçmiş (son N gün, varsayılan 30; {@code before} ile sayfalama, {@code limit} max 100).</li>
     * </ul>
     * {@code state} verilmişse {@code ACTION} olmalıdır; aksi halde 400.
     */
    @GetMapping
    public List<NotificationFeedService.FeedItem> day(@AuthenticationPrincipal CustomUserDetails user,
                                                      @RequestParam(required = false)
                                                      @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                                      @RequestParam(required = false) String state,
                                                      @RequestParam(required = false) Boolean history,
                                                      @RequestParam(required = false) Integer days,
                                                      @RequestParam(required = false)
                                                      @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime before,
                                                      @RequestParam(required = false) Integer limit) {
        if ("ACTION".equalsIgnoreCase(state)) {
            int d = days == null ? 7 : days;
            return feed.pending(user, d);
        }
        if (Boolean.TRUE.equals(history)) {
            int d = days == null ? 30 : days;
            int l = limit == null ? 50 : limit;
            return feed.history(user, d, before, l);
        }
        if (state != null) {
            throw new BadRequestException("Geçersiz durum");
        }
        return feed.day(user, date);
    }
}
