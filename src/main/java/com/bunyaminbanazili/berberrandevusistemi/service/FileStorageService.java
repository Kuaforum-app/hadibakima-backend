package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException;
import com.bunyaminbanazili.berberrandevusistemi.response.UploadResponse;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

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

    public FileStorageService(AppProperties props) {
        this.root = Paths.get(props.uploadDir()).toAbsolutePath().normalize();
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
        boolean image = IMAGE_EXT.contains(ext);
        boolean video = VIDEO_EXT.contains(ext);
        if (!image && !video) {
            throw new BadRequestException("Sadece fotoğraf (jpg, png, webp, heic) veya video (mp4, mov, webm) yüklenebilir");
        }
        String type = file.getContentType();
        if (type != null && !type.isBlank() && !type.startsWith(image ? "image/" : "video/")
                && !type.equals("application/octet-stream")) {
            throw new BadRequestException("Dosya türü uzantısıyla uyuşmuyor");
        }
        if (image && file.getSize() > MAX_IMAGE_BYTES) throw new BadRequestException("Fotoğraf en fazla 10 MB olabilir");

        String filename = UUID.randomUUID() + "." + ext;
        Path dir = root.resolve(String.valueOf(businessId)).normalize();
        try (InputStream in = file.getInputStream()) {
            Files.createDirectories(dir);
            Files.copy(in, dir.resolve(filename), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new IllegalStateException("Dosya kaydedilemedi", e);
        }
        return new UploadResponse("/uploads/" + businessId + "/" + filename, image ? "IMAGE" : "VIDEO");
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

    /** "/uploads/{businessId}/dosya.jpg" biçimindeki tek dosyayı siler (başka yere işaret eden linklere dokunmaz). */
    public void deleteByUrl(String url) {
        if (url == null || !url.startsWith("/uploads/")) return;
        Path file = root.resolve(url.substring("/uploads/".length())).normalize();
        if (!file.startsWith(root)) return;
        try {
            Files.deleteIfExists(file);
        } catch (IOException ignored) {
            // silinemeyen dosya hesabı silmeye engel değil
        }
    }
}
