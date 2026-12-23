package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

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
    /** Belleğe açılacak en büyük görsel: 40 megapiksel, kenar başına 12.000 px (piksel bombasına karşı). */
    private static final long MAX_PIXELS = 40_000_000L;
    private static final int MAX_SIDE = 12_000;

    private final Path root;
    private final Semaphore permits = new Semaphore(2);

    public ThumbnailService(AppProperties props) {
        this.root = Paths.get(props.uploadDir()).toAbsolutePath().normalize();
    }

    /**
     * Görselin piksel boyutlarını (genişlik, yükseklik) döner; yalnız başlık okunur, görsel çözülmez.
     * Sınırlar aşıldığında veya okunamadığında null döner.
     */
    private static int[] dimensions(Path file) {
        try (ImageInputStream in = ImageIO.createImageInputStream(file.toFile())) {
            if (in == null) return null;
            var readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) return null;
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                int w = reader.getWidth(0);
                int h = reader.getHeight(0);
                if (w <= 0 || h <= 0 || w > MAX_SIDE || h > MAX_SIDE || (long) w * h > MAX_PIXELS) {
                    return null;
                }
                return new int[]{w, h};
            } finally {
                reader.dispose();
            }
        } catch (Exception e) {
            return null;
        }
    }

    /** İstenen genişlik beyaz listede mi? Değilse istek reddedilir (CPU tüketimini sınırlar). */
    public static boolean allowed(int width) {
        return ALLOWED_WIDTHS.contains(width);
    }

    /**
     * Hedef genişlik için alt örneklemeli okuma yapar; tam çözünürlükte görsel belleğe yüklenmez.
     * @param file kaynak dosya
     * @param targetWidth istenen hedef genişlik
     * @return alt örneklemeli BufferedImage; okuyucu yoksa null
     */
    private static BufferedImage readSubsampled(Path file, int targetWidth) {
        try (ImageInputStream in = ImageIO.createImageInputStream(file.toFile())) {
            if (in == null) return null;
            var readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) return null;
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                int w = reader.getWidth(0);
                int step = Math.max(1, w / (targetWidth * 2));
                ImageReadParam param = reader.getDefaultReadParam();
                param.setSourceSubsampling(step, step, 0, 0);
                return reader.read(0, param);
            } finally {
                reader.dispose();
            }
        } catch (Exception e) {
            return null;
        }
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

        boolean acquired = false;
        try {
            acquired = permits.tryAcquire(3, TimeUnit.SECONDS);
            if (!acquired) {
                log.debug("Küçük kopya üretimi bekleme süresi doldu: {}", relativePath);
                return null;
            }

            int[] dims = dimensions(original);
            if (dims == null) {
                log.warn("Küçük kopya üretilmedi, görsel çok büyük ya da okunamadı: {}", relativePath);
                return null;
            }
            int srcWidth = dims[0];
            if (srcWidth <= width) return original;

            BufferedImage src = readSubsampled(original, width);
            if (src == null) return null;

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
            // Önce geçici dosya, sonra tek hamlede taşıma: aynı anda gelen istek yarım görsel okumasın
            Path tmp = null;
            try {
                Files.createDirectories(dir);
                String format = ext.equals("png") ? "png" : "jpg";
                tmp = Files.createTempFile(dir, "thumb-", ".tmp");
                boolean written = ImageIO.write(out, format, tmp.toFile());
                if (!written) {
                    return null;
                }
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                return target;
            } finally {
                if (tmp != null) {
                    Files.deleteIfExists(tmp);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (OutOfMemoryError e) {
            log.warn("Küçük kopya üretimi sırasında bellek yetersiz: {}", relativePath, e);
            return null;
        } catch (Exception e) {
            // Bozuk/okunamayan görsel veya eklentisiz tür: sessizce özgün dosyaya düşülür.
            log.debug("Küçük kopya üretilemedi ({}): {}", relativePath, e.getMessage());
            return null;
        } finally {
            if (acquired) {
                permits.release();
            }
        }
    }
}
