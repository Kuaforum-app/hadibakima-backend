package com.bunyaminbanazili.berberrandevusistemi.controller;

import com.bunyaminbanazili.berberrandevusistemi.service.ThumbnailService;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Yüklenen fotoğrafların küçük kopyalarını servis eder: {@code /thumbs/{businessId}/{dosya}?w=480}.
 *
 * Neden ayrı bir yol: {@code /uploads/**} statik kaynak işleyicisine bağlı; oraya sorgu parametresi
 * eklemek mümkün değil. Arayüz `srcset` ile ekranına uygun genişliği ister, tarayıcı yalnız birini
 * indirir (mobil veri tasarrufu). Türev üretilemezse özgün dosya döner — sayfa asla kırılmaz.
 */
@RestController
public class ThumbnailController {

    /** Yol parçalarında yalnız güvenli karakterler: ".." ve ayraç enjeksiyonunu baştan engeller. */
    private static final Pattern SAFE_SEGMENT = Pattern.compile("^[A-Za-z0-9._-]+$");

    private final ThumbnailService thumbs;

    public ThumbnailController(ThumbnailService thumbs) {
        this.thumbs = thumbs;
    }

    @GetMapping("/thumbs/{businessId}/{file}")
    public ResponseEntity<Resource> thumb(@PathVariable String businessId,
                                          @PathVariable String file,
                                          @RequestParam(name = "w", required = false) Integer width) {
        if (!SAFE_SEGMENT.matcher(businessId).matches() || !SAFE_SEGMENT.matcher(file).matches()
                || file.contains("..") || businessId.contains("..")) {
            return ResponseEntity.notFound().build();
        }
        // Genişlik verilmezse 480; beyaz liste dışındaki değer reddedilir (CPU tüketimini sınırlar).
        int w = width == null ? 480 : width;
        if (!ThumbnailService.allowed(w)) {
            return ResponseEntity.badRequest().build();
        }

        Path path = thumbs.thumbFor(businessId + "/" + file, w);
        if (path == null) {
            return ResponseEntity.notFound().build();
        }
        MediaType type = file.toLowerCase(Locale.ROOT).endsWith(".png") ? MediaType.IMAGE_PNG : MediaType.IMAGE_JPEG;
        return ResponseEntity.ok()
                .contentType(type)
                .cacheControl(CacheControl.maxAge(Duration.ofDays(30)).cachePublic().immutable())
                .body(new FileSystemResource(path));
    }
}
