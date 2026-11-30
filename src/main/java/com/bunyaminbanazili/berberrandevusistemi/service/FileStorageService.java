package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException;
import com.bunyaminbanazili.berberrandevusistemi.response.UploadResponse;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Fotoğraf/video yükleme. Sadece izin verilen uzantılar kabul edilir (HTML/JS gibi dosyalar
 * yüklenip sitenizden yayınlanamaz). Dosyalar işletme klasörlerine ayrılır: uploads/{businessId}/...
 * Canlıda S3 / Cloudinary gibi bir depolamaya geçmek için sadece bu sınıf değiştirilir.
 */
@Service
public class FileStorageService {

    private static final Set<String> IMAGE_EXT = Set.of("jpg", "jpeg", "png", "webp", "heic", "heif");
    private static final Set<String> VIDEO_EXT = Set.of("mp4", "mov", "webm", "m4v");
    private static final long MAX_IMAGE_BYTES = 10L * 1024 * 1024;

    private final Path root;
    private final long quotaBytes;

    public FileStorageService(AppProperties props, @Value("${app.upload-quota-mb:2048}") long quotaMb) {
        this.root = Paths.get(props.uploadDir()).toAbsolutePath().normalize();
        this.quotaBytes = quotaMb * 1024 * 1024;
    }

    @PostConstruct
    void init() throws IOException {
        Files.createDirectories(root);
    }

    public UploadResponse store(Long businessId, MultipartFile file) {
        if (file == null || file.isEmpty()) throw new BadRequestException("Dosya boş");
        String original = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        int dot = original.lastIndexOf('.');
        String ext = dot >= 0 ? original.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
        if (ext.equals("jpeg")) ext = "jpg";
        boolean declaredImage = IMAGE_EXT.contains(ext);
        boolean declaredVideo = VIDEO_EXT.contains(ext);
        if (!declaredImage && !declaredVideo) {
            throw new BadRequestException("Sadece fotoğraf (jpg, png, webp, heic) veya video (mp4, mov, webm) yüklenebilir");
        }
        if (declaredImage && file.getSize() > MAX_IMAGE_BYTES) throw new BadRequestException("Fotoğraf en fazla 10 MB olabilir");

        // Depolama kotası kontrolü: dosyayı okumadan önce
        Path dir = root.resolve(String.valueOf(businessId)).normalize();
        if (usedBytes(dir) + file.getSize() > quotaBytes) {
            throw new BadRequestException("İşletmenin depolama alanı doldu (" + (quotaBytes / (1024 * 1024)) + " MB). Kullanmadığınız fotoğraf ve videoları silin.");
        }

        // Uzantıya ve istemcinin Content-Type'ına GÜVENİLMEZ: dosyanın gerçek türü ilk baytlardan okunur.
        MediaTypeSniffer.Sniffed sniffed;
        try (InputStream raw = file.getInputStream(); InputStream in = new BufferedInputStream(raw)) {
            sniffed = MediaTypeSniffer.sniff(in);
            if (sniffed == null) {
                throw new BadRequestException("Dosyanın içeriği tanınmadı. Geçerli bir fotoğraf veya video yükleyin.");
            }
            if (declaredImage != sniffed.image()) {
                throw new BadRequestException("Dosya uzantısı içeriğiyle uyuşmuyor");
            }
            if (!sniffed.extension().equals(ext) && !(sniffed.image() && "heic".equals(sniffed.extension())
                    && Set.of("heic", "heif").contains(ext))) {
                throw new BadRequestException("Dosya uzantısı içeriğiyle uyuşmuyor (içerik: " + sniffed.extension() + ")");
            }

            // Dosya adı içerikten türetilen uzantıyla yazılır; uzantı artık istemciden gelmiyor.
            String filename = UUID.randomUUID() + "." + sniffed.extension();
            try {
                Files.createDirectories(dir);
                Files.copy(in, dir.resolve(filename), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                throw new IllegalStateException("Dosya kaydedilemedi", e);
            }
            return new UploadResponse("/uploads/" + businessId + "/" + filename, sniffed.image() ? "IMAGE" : "VIDEO");
        } catch (IOException e) {
            throw new IllegalStateException("Dosya okunamadı", e);
        }
    }

    /** Hesap silinirken: işletmenin bütün dosyaları (uploads/{businessId}). Hata olursa sessizce geçer. */
    public void deleteBusinessFiles(Long businessId) {
        Path dir = root.resolve(String.valueOf(businessId)).normalize();
        if (!dir.startsWith(root) || !Files.isDirectory(dir)) return;
        try (var files = Files.walk(dir)) {
            files.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                    // kalan dosya sonraki temizlikte silinebilir
                }
            });
        } catch (IOException ignored) {
            // klasör okunamadı
        }
    }

    /**
     * İşletmenin KENDİ klasöründeki tek dosyayı siler: "/uploads/{businessId}/dosya.jpg".
     * Başka işletmeyi ya da klasör dışını gösteren adreste hiçbir şey yapmaz (kiracılar arası silme engeli).
     * Varsa dosyanın küçük kopyaları (.thumbs/{ad}-{genişlik}.*) da silinir.
     */
    public void deleteOwnedByUrl(Long businessId, String url) {
        if (businessId == null || url == null) return;
        String prefix = "/uploads/" + businessId + "/";
        if (!url.startsWith(prefix)) return;
        Path dir = root.resolve(String.valueOf(businessId)).normalize();
        Path file = dir.resolve(url.substring(prefix.length())).normalize();
        if (!dir.startsWith(root) || !dir.equals(file.getParent()) || !Files.isRegularFile(file)) return;
        try {
            Files.deleteIfExists(file);
        } catch (IOException ignored) {
            // silinemeyen dosya işlemi engellemez
            return;
        }
        String name = file.getFileName().toString();
        int dot = name.lastIndexOf('.');
        Path thumbs = dir.resolve(".thumbs");
        if (dot <= 0 || !Files.isDirectory(thumbs)) return;
        String base = name.substring(0, dot) + "-";
        try (var list = Files.list(thumbs)) {
            list.filter(p -> p.getFileName().toString().startsWith(base)).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                    // kalan küçük kopya zararsız
                }
            });
        } catch (IOException ignored) {
            // klasör okunamadı
        }
    }

    private static long usedBytes(Path dir) {
        if (!Files.isDirectory(dir)) return 0L;
        try (var walk = Files.walk(dir)) {
            return walk.filter(Files::isRegularFile)
                    .mapToLong(p -> {
                        try {
                            return Files.size(p);
                        } catch (IOException e) {
                            return 0L;
                        }
                    })
                    .sum();
        } catch (IOException e) {
            return 0L;
        }
    }
}
