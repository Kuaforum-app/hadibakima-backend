package com.bunyaminbanazili.berberrandevusistemi.controller;

import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessRepository;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.Optional;

/**
 * Link önizlemesi. WhatsApp, Instagram, Facebook, X, Telegram gibi uygulamalar linki paylaşınca sayfayı
 * JavaScript çalıştırmadan okur; PWA boş görünür. Caddy bu botları /b/{slug} yerine buraya yönlendirir ve
 * işletmenin adı, açıklaması ve fotoğrafıyla dolu küçük bir HTML döner (Open Graph etiketleri).
 * İnsan ziyaretçiler doğrudan PWA'yı görür.
 */
@RestController
public class SharePreviewController {

    private final BusinessRepository businesses;
    private final AppProperties props;

    public SharePreviewController(BusinessRepository businesses, AppProperties props) {
        this.businesses = businesses;
        this.props = props;
    }

    @GetMapping(value = "/paylas/b/{slug}", produces = MediaType.TEXT_HTML_VALUE)
    @Transactional(readOnly = true)
    public ResponseEntity<String> business(@PathVariable String slug) {
        String base = base();
        Optional<Business> found = businesses.findBySlug(slug).filter(b -> b.isActive() && b.isPublished());
        if (found.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).contentType(MediaType.TEXT_HTML)
                    .body(page("HadiBakıma · Online randevu", "Kuaför, güzellik salonu, masaj, spa ve nail art için online randevu sistemi. Müşteriniz QR kodu okutur, siz onaylarsınız.",
                            base + "/icons/icon-512.png", base, false));
        }
        Business b = found.get();
        String title = b.getName() + " · Online randevu";
        String description = description(b);
        String image = absolute(firstImage(b), base);
        String url = base + "/b/" + b.getSlug();
        return ResponseEntity.ok()
                .contentType(MediaType.TEXT_HTML)
                .cacheControl(CacheControl.maxAge(Duration.ofMinutes(10)).cachePublic())
                .body(page(title, description, image, url, true));
    }

    static String description(Business b) {
        String bio = b.getBio() == null ? "" : b.getBio().replaceAll("\\s+", " ").trim();
        if (!bio.isEmpty()) return bio.length() > 180 ? bio.substring(0, 177).trim() + "…" : bio;
        String where = b.getAddress() == null || b.getAddress().isBlank() ? "" : b.getAddress().trim() + " · ";
        return where + "Hesap açmadan online randevu iste.";
    }

    private static String firstImage(Business b) {
        if (notBlank(b.getCoverImageUrl())) return b.getCoverImageUrl();
        if (!b.getGalleryImages().isEmpty()) return b.getGalleryImages().get(0);
        if (notBlank(b.getAvatarUrl())) return b.getAvatarUrl();
        return "/icons/icon-512.png";
    }

    private static String absolute(String url, String base) {
        if (url.startsWith("http://") || url.startsWith("https://")) return url;
        return base + (url.startsWith("/") ? url : "/" + url);
    }

    private String base() {
        String base = props.publicBaseUrl();
        return base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
    }

    private static String page(String title, String description, String image, String url, boolean found) {
        String t = esc(title), d = esc(description), i = esc(image), u = esc(url);
        return """
                <!doctype html>
                <html lang="tr">
                <head>
                <meta charset="utf-8">
                <title>%s</title>
                <meta name="description" content="%s">
                <link rel="canonical" href="%s">
                <meta property="og:type" content="website">
                <meta property="og:site_name" content="HadiBakıma">
                <meta property="og:locale" content="tr_TR">
                <meta property="og:title" content="%s">
                <meta property="og:description" content="%s">
                <meta property="og:url" content="%s">
                <meta property="og:image" content="%s">
                <meta name="twitter:card" content="summary_large_image">
                <meta name="twitter:title" content="%s">
                <meta name="twitter:description" content="%s">
                <meta name="twitter:image" content="%s">
                %s
                </head>
                <body>
                <h1>%s</h1>
                <p>%s</p>
                <p><a href="%s">Randevu iste</a></p>
                </body>
                </html>
                """.formatted(t, d, u, t, d, u, i, t, d, i,
                found ? "" : "<meta name=\"robots\" content=\"noindex\">", t, d, u);
    }

    static String esc(String s) {
        if (s == null) return "";
        StringBuilder out = new StringBuilder(s.length());
        for (char c : s.toCharArray()) {
            switch (c) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                case '\'' -> out.append("&#39;");
                default -> out.append(c);
            }
        }
        return out.toString();
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
