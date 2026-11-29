package com.bunyaminbanazili.berberrandevusistemi.controller;

import com.bunyaminbanazili.berberrandevusistemi.notification.NotificationFeedService;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/** Uygulamadaki "Bildirimler" ekranı. Sahip işletmenin tümünü, çalışan yalnız kendisininkileri görür. */
@RestController
@RequestMapping("/api/panel/notifications")
public class NotificationLogController {

    private final NotificationFeedService feed;

    public NotificationLogController(NotificationFeedService feed) {
        this.feed = feed;
    }

    /** {@code ?date=2026-11-30} (boşsa bugün). Yapılması gerekenler en üstte. */
    @GetMapping
    public List<NotificationFeedService.FeedItem> day(@AuthenticationPrincipal CustomUserDetails user,
                                                      @RequestParam(required = false)
                                                      @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return feed.day(user, date);
    }
}
