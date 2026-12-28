package com.bunyaminbanazili.berberrandevusistemi.controller;

import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessRepository;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;

/**
 * Arama motorları için robots.txt ve sitemap.xml. Site adresi (PUBLIC_BASE_URL) sunucuya göre değiştiği
 * ve işletmeler sürekli eklendiği için dosya değil, buradan üretilir. Caddy /robots.txt ve /sitemap.xml
 * isteklerini /paylas/... adresine aktarır (geliştirmede Vite aynısını yapar).
 */
@RestController
public class SeoController {

    private final BusinessRepository businesses;
    private final AppProperties props;

    public SeoController(BusinessRepository businesses, AppProperties props) {
        this.businesses = businesses;
        this.props = props;
    }

    @GetMapping(value = "/paylas/robots.txt", produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> robots() {
        String body = """
                User-agent: *
                Allow: /
                Disallow: /r/
                Disallow: /davet/
                Disallow: /randevularim
                Disallow: /yonetim
                Disallow: /api/

                Sitemap: %s/sitemap.xml
                """.formatted(base());
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(Duration.ofHours(12)).cachePublic()).body(body);
    }

    @GetMapping(value = "/paylas/sitemap.xml", produces = MediaType.APPLICATION_XML_VALUE)
    @Transactional(readOnly = true)
    public ResponseEntity<String> sitemap() {
        String base = base();
        StringBuilder xml = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
                .append("<urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\">\n");
        url(xml, base + "/", "weekly", "0.8");
        url(xml, base + "/ara", "daily", "0.7"); // Randevu al: anlaşmalı işletmeler
        url(xml, base + "/kuafor", "monthly", "0.8");
        url(xml, base + "/guzellik-salonu", "monthly", "0.8");
        url(xml, base + "/spa-masaj", "monthly", "0.8");
        url(xml, base + "/nail-art", "monthly", "0.8");
        for (Business b : businesses.findByActiveTrueAndPublishedTrueOrderByIdAsc()) {
            url(xml, base + "/b/" + b.getSlug(), "daily", "1.0");
        }
        url(xml, base + "/hakkimizda", "yearly", "0.3");
        url(xml, base + "/gizlilik", "yearly", "0.2");
        url(xml, base + "/kullanim-kosullari", "yearly", "0.2");
        url(xml, base + "/iletisim", "yearly", "0.2");
        url(xml, base + "/mesafeli-satis-sozlesmesi", "yearly", "0.2");
        url(xml, base + "/iptal-ve-iade", "yearly", "0.2");
        url(xml, base + "/hesap-silme", "yearly", "0.1");
        xml.append("</urlset>\n");
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePublic()).body(xml.toString());
    }

    private static void url(StringBuilder xml, String loc, String freq, String priority) {
        xml.append("  <url><loc>").append(escape(loc)).append("</loc><changefreq>").append(freq)
                .append("</changefreq><priority>").append(priority).append("</priority></url>\n");
    }

    private static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private String base() {
        String base = props.publicBaseUrl();
        return base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
    }
}
