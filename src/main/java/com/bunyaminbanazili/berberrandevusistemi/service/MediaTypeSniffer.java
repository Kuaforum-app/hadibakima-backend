package com.bunyaminbanazili.berberrandevusistemi.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;

/**
 * Yüklenen dosyanın GERÇEK türünü ilk baytlardan (magic bytes) belirler.
 *
 * Neden gerekli: uzantı ve istemcinin bildirdiği Content-Type saldırganın elindedir.
 * "foto.jpg" adıyla gönderilen bir HTML/SVG/JS dosyası, tarayıcıda aynı kaynak altında
 * çalıştırılabilir (depolanmış XSS). Bu sınıf dosyanın içeriğine bakar; uzantıyla
 * uyuşmayan dosya hiç kaydedilmez ve kaydedilen dosyanın uzantısı da içerikten türetilir.
 */
final class MediaTypeSniffer {

    /** Tanınan tür: kanonik uzantı ve yayınlanacak Content-Type. */
    record Sniffed(String extension, String contentType, boolean image) {
    }

    private static final Set<String> HEIF_BRANDS = Set.of("heic", "heix", "hevc", "hevx", "heis", "hevm", "hevs", "mif1", "msf1");
    private static final Set<String> MP4_BRANDS = Set.of("isom", "iso2", "iso4", "iso5", "iso6", "mp41", "mp42", "avc1",
            "dash", "m4v ", "m4vh", "msnv", "M4V ", "M4VP", "qt  ");

    private MediaTypeSniffer() {
    }

    /** Dosyanın ilk 32 baytını okuyup türü belirler; tanınmıyorsa null. Akışı tüketmez (mark/reset). */
    static Sniffed sniff(InputStream in) throws IOException {
        if (!in.markSupported()) return null;
        in.mark(64);
        try {
            byte[] head = in.readNBytes(32);
            if (head.length < 12) return null;
            return detect(head);
        } finally {
            in.reset();
        }
    }

    private static Sniffed detect(byte[] h) {
        // JPEG: FF D8 FF
        if (u(h, 0) == 0xFF && u(h, 1) == 0xD8 && u(h, 2) == 0xFF) {
            return new Sniffed("jpg", "image/jpeg", true);
        }
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if (u(h, 0) == 0x89 && u(h, 1) == 0x50 && u(h, 2) == 0x4E && u(h, 3) == 0x47
                && u(h, 4) == 0x0D && u(h, 5) == 0x0A && u(h, 6) == 0x1A && u(h, 7) == 0x0A) {
            return new Sniffed("png", "image/png", true);
        }
        // WebP: "RIFF" .... "WEBP"
        if (ascii(h, 0, 4).equals("RIFF") && ascii(h, 8, 4).equals("WEBP")) {
            return new Sniffed("webp", "image/webp", true);
        }
        // WebM / Matroska: EBML başlığı 1A 45 DF A3
        if (u(h, 0) == 0x1A && u(h, 1) == 0x45 && u(h, 2) == 0xDF && u(h, 3) == 0xA3) {
            return new Sniffed("webm", "video/webm", false);
        }
        // ISO tabanlı (MP4 / MOV / HEIF): 4. bayttan sonra "ftyp"
        if (ascii(h, 4, 4).equals("ftyp")) {
            String brand = ascii(h, 8, 4);
            if (HEIF_BRANDS.contains(brand)) return new Sniffed("heic", "image/heic", true);
            if ("qt  ".equals(brand)) return new Sniffed("mov", "video/quicktime", false);
            if (MP4_BRANDS.contains(brand)) {
                return new Sniffed("m4v".equalsIgnoreCase(brand.trim()) ? "m4v" : "mp4",
                        "video/mp4", false);
            }
            // Bilinmeyen ISO markası: video kutusu olduğu kesin ama türü belirsiz → mp4 kabul etme.
            return null;
        }
        // Eski QuickTime: doğrudan "moov" / "mdat" / "free" / "wide" atomu ile başlar
        String first = ascii(h, 4, 4).toLowerCase(Locale.ROOT);
        if (first.equals("moov") || first.equals("mdat") || first.equals("wide")) {
            return new Sniffed("mov", "video/quicktime", false);
        }
        return null;
    }

    private static int u(byte[] b, int i) {
        return b[i] & 0xFF;
    }

    private static String ascii(byte[] b, int offset, int length) {
        return new String(b, offset, length, StandardCharsets.US_ASCII);
    }
}
