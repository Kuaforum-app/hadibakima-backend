package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Set;

/**
 * Yüklenen fotoğrafların küçük kopyalarını üretir (mobil veri tasarrufu).
 *
 * Neden: galeriye yüklenen 1600px fotoğraf 390px ekranda da tam boyut indiriliyordu. Bir işletme
 * sayfasında 12 fotoğraf açan müşteri onlarca MB harcıyordu. Burada her fotoğraf için 480px'lik
 * bir türev üretilir; arayüz `srcset` ile ekranına uygun olanı seçer.
 *
 * Sınırlar:
 * - Yalnız JPEG/PNG işlenir (JDK'nın ImageIO'su bunları bilir; WebP/HEIC için eklenti gerekir).
 *   İşlenemeyen türde küçük kopya üretilmez, arayüz özgün dosyaya düşer.
 * - Türev, özgün dosyanın yanındaki {@code .thumbs/} klasöründe tutulur ve bir kez üretilir.
 * - Üretim başarısız olursa istek yine özgün dosyayı servis eder (küçük kopya yüzünden sayfa kırılmaz).
 */
@Service
public class ThumbnailService {

    private static final Logger log = LoggerFactory.getLogger(ThumbnailService.class);

    /** İzin verilen genişlikler: istemci ?w= ile seçer. Beyaz liste, rastgele boyut üretimini engeller. */
    public static final Set<Integer> ALLOWED_WIDTHS = Set.of(160, 320, 480, 800);

    private static final Set<String> SOURCE_EXT = Set.of("jpg", "jpeg", "png");
    private static final String THUMB_DIR = ".thumbs";

    private final Path root;

    public ThumbnailService(AppProperties props) {
        this.root = Paths.get(props.uploadDir()).toAbsolutePath().normalize();
    }

    /** İstenen genişlik beyaz listede mi? Değilse istek reddedilir (CPU tüketimini sınırlar). */
    public static boolean allowed(int width) {
        return ALLOWED_WIDTHS.contains(width);
    }

    /**
     * Küçük kopyanın yolunu döner; gerekiyorsa üretir.
     *
     * @param relativePath "/uploads/3/uuid.jpg" → "3/uuid.jpg"
     * @return türev dosya; üretilemiyorsa null (çağıran özgün dosyayı servis eder)
     */
    public Path thumbFor(String relativePath, int width) {
        Path original = root.resolve(relativePath).normalize();
        if (!original.startsWith(root) || !Files.isRegularFile(original)) return null;

        String name = original.getFileName().toString();
        int dot = name.lastIndexOf('.');
        if (dot < 0) return null;
        String ext = name.substring(dot + 1).toLowerCase();
        if (!SOURCE_EXT.contains(ext)) return null;

        String base = name.substring(0, dot);
        Path dir = original.getParent().resolve(THUMB_DIR);
        Path target = dir.resolve(base + "-" + width + "." + (ext.equals("png") ? "png" : "jpg"));
        if (Files.isRegularFile(target)) return target;

        try {
            BufferedImage src = ImageIO.read(original.toFile());
            if (src == null) return null;
            // Zaten küçükse büyütme: küçük kopya anlamsız olur.
            if (src.getWidth() <= width) return original;

            int h = Math.max(1, (int) Math.round(src.getHeight() * (width / (double) src.getWidth())));
            BufferedImage out = new BufferedImage(width, h, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = out.createGraphics();
            try {
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
                // PNG saydamlığı JPEG'e yazılırken siyah olmasın: beyaz zemin
                g.setColor(java.awt.Color.WHITE);
                g.fillRect(0, 0, width, h);
                g.drawImage(src, 0, 0, width, h, null);
            } finally {
                g.dispose();
            }
            Files.createDirectories(dir);
            String format = ext.equals("png") ? "png" : "jpg";
            ImageIO.write(out, format, target.toFile());
            return Files.isRegularFile(target) ? target : null;
        } catch (Exception e) {
            // Bozuk/okunamayan görsel veya eklentisiz tür: sessizce özgün dosyaya düşülür.
            log.debug("Küçük kopya üretilemedi ({}): {}", relativePath, e.getMessage());
            return null;
        }
    }
}
