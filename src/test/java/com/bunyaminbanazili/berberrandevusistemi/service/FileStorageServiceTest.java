package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException;
import com.bunyaminbanazili.berberrandevusistemi.response.UploadResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;
import org.springframework.mock.web.MockMultipartFile;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FileStorageServiceTest {

    @TempDir
    Path tempDir;

    private FileStorageService service;
    private AppProperties props;

    @BeforeEach
    void setUp() throws IOException {
        props = Mockito.mock(AppProperties.class);
        Mockito.when(props.uploadDir()).thenReturn(tempDir.toString());
        service = new FileStorageService(props, 2048L);
        service.init();
    }

    private MockMultipartFile createPngFile(String name, byte[] content) {
        return new MockMultipartFile("file", name, "image/png", content);
    }

    private byte[] generatePngBytes() throws IOException {
        BufferedImage img = new BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB);
        img.setRGB(0, 0, 0xFFFF0000);
        img.setRGB(1, 0, 0xFF00FF00);
        img.setRGB(0, 1, 0xFF0000FF);
        img.setRGB(1, 1, 0xFFFFFF00);
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(img, "PNG", baos);
        return baos.toByteArray();
    }

    @Test
    void gecerliPngYukleninceDonenAdresUploadsIleBaslarVeDosyaDiskteVar() throws IOException {
        byte[] png = generatePngBytes();
        MockMultipartFile file = createPngFile("test.png", png);

        UploadResponse response = service.store(1L, file);

        assertThat(response.url()).startsWith("/uploads/1/");
        Path saved = tempDir.resolve(response.url().substring("/uploads/".length())).normalize();
        assertThat(Files.isRegularFile(saved)).isTrue();
        assertThat(Files.size(saved)).isEqualTo(png.length);
    }

    @Test
    void htmlIcerikPngUzantiylaYuklenirseReddedilir() throws IOException {
        String html = "<html><script>alert(1)</script></html>";
        MockMultipartFile file = new MockMultipartFile("file", "evil.png", "image/png", html.getBytes());

        assertThatThrownBy(() -> service.store(1L, file))
                .isInstanceOf(BadRequestException.class);
        // Reddedilen dosya diske hiç yazılmamalı
        assertThat(Files.exists(tempDir.resolve("1"))).isFalse();
    }

    @Test
    void deleteOwnedByUrl_kendiDosyasi_siler() throws IOException {
        byte[] png = generatePngBytes();
        MockMultipartFile file = createPngFile("test.png", png);
        UploadResponse response = service.store(1L, file);
        Path saved = tempDir.resolve(response.url().substring("/uploads/".length())).normalize();

        service.deleteOwnedByUrl(1L, response.url());

        assertThat(Files.exists(saved)).isFalse();
    }

    @Test
    void deleteOwnedByUrl_baskaIsletmeDosyasi_silmez() throws IOException {
        byte[] png = generatePngBytes();
        MockMultipartFile file = createPngFile("test.png", png);
        UploadResponse response = service.store(2L, file);
        Path saved = tempDir.resolve(response.url().substring("/uploads/".length())).normalize();

        service.deleteOwnedByUrl(1L, response.url());

        assertThat(Files.exists(saved)).isTrue();
    }

    @Test
    void deleteOwnedByUrl_yolGezinmeIleUstKlasor_hicbirSeySilmez() throws IOException {
        byte[] png = generatePngBytes();
        MockMultipartFile file = createPngFile("test.png", png);
        UploadResponse response = service.store(2L, file);
        Path saved = tempDir.resolve(response.url().substring("/uploads/".length())).normalize();

        String traversalUrl = "/uploads/1/../2/" + saved.getFileName();
        service.deleteOwnedByUrl(1L, traversalUrl);

        assertThat(Files.exists(saved)).isTrue();
    }

    @Test
    void deleteOwnedByUrl_kucukKopyalariDaSiler_baskaDosyaKucukKopyasinaDokunmaz() throws IOException {
        byte[] png = generatePngBytes();
        MockMultipartFile file1 = createPngFile("a.png", png);
        MockMultipartFile file2 = createPngFile("b.png", png);
        UploadResponse resp1 = service.store(1L, file1);
        UploadResponse resp2 = service.store(1L, file2);

        Path file1Path = tempDir.resolve(resp1.url().substring("/uploads/".length())).normalize();
        Path file2Path = tempDir.resolve(resp2.url().substring("/uploads/".length())).normalize();

        String name1 = file1Path.getFileName().toString();
        String base1 = name1.substring(0, name1.lastIndexOf('.'));
        Path thumbsDir = file1Path.getParent().resolve(".thumbs");
        Path thumb160 = thumbsDir.resolve(base1 + "-160.png");
        Path thumb320 = thumbsDir.resolve(base1 + "-320.png");
        Files.createDirectories(thumbsDir);
        Files.write(thumb160, "thumb160".getBytes());
        Files.write(thumb320, "thumb320".getBytes());

        String name2 = file2Path.getFileName().toString();
        String base2 = name2.substring(0, name2.lastIndexOf('.'));
        Path thumb2_160 = thumbsDir.resolve(base2 + "-160.png");
        Files.write(thumb2_160, "thumb2_160".getBytes());

        service.deleteOwnedByUrl(1L, resp1.url());

        assertThat(Files.exists(file1Path)).isFalse();
        assertThat(Files.exists(thumb160)).isFalse();
        assertThat(Files.exists(thumb320)).isFalse();
        assertThat(Files.exists(file2Path)).isTrue();
        assertThat(Files.exists(thumb2_160)).isTrue();
    }

    @Test
    void deleteOwnedByUrl_nullBosVeDisAdres_istisnaFirlatmaz() {
        service.deleteOwnedByUrl(1L, null);
        service.deleteOwnedByUrl(1L, "");
        service.deleteOwnedByUrl(1L, "https://evil.com/file.png");
        service.deleteOwnedByUrl(1L, "/uploads/1/");
        service.deleteOwnedByUrl(1L, "/uploads/1/../etc/passwd");
    }

    @Test
    void deleteBusinessFiles_isletme1KlasorunuSiler_isletme2Dokunmaz() throws IOException {
        byte[] png = generatePngBytes();
        MockMultipartFile file1 = createPngFile("a.png", png);
        MockMultipartFile file2 = createPngFile("b.png", png);
        UploadResponse resp1 = service.store(1L, file1);
        UploadResponse resp2 = service.store(2L, file2);

        Path file1Path = tempDir.resolve(resp1.url().substring("/uploads/".length())).normalize();
        Path file2Path = tempDir.resolve(resp2.url().substring("/uploads/".length())).normalize();
        Path dir1 = file1Path.getParent();
        Path dir2 = file2Path.getParent();

        service.deleteBusinessFiles(1L);

        assertThat(Files.exists(file1Path)).isFalse();
        assertThat(Files.exists(dir1)).isFalse();
        assertThat(Files.exists(file2Path)).isTrue();
        assertThat(Files.exists(dir2)).isTrue();
    }
}
