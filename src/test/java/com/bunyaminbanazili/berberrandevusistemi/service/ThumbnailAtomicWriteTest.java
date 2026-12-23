package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ThumbnailAtomicWriteTest {

    @TempDir
    Path dir;

    private ThumbnailService service;

    @BeforeEach
    void setUp() {
        AppProperties props = mock(AppProperties.class);
        when(props.uploadDir()).thenReturn(dir.toString());
        service = new ThumbnailService(props);
    }

    private Path writePng(String rel, int w, int h) throws Exception {
        Path p = dir.resolve(rel);
        Files.createDirectories(p.getParent());
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        ImageIO.write(img, "png", p.toFile());
        return p;
    }

    @Test
    void atomikYazimSonraTmpDosyasiKalmaz() throws Exception {
        Path original = writePng("1/foto.png", 1600, 1200);
        Path thumb = service.thumbFor("1/foto.png", 480);
        assertThat(thumb).isNotNull();

        Path thumbDir = original.getParent().resolve(".thumbs");
        boolean tmpKaldi = false;
        if (Files.isDirectory(thumbDir)) {
            try (var entries = Files.list(thumbDir)) {
                for (Path p : entries.toList()) {
                    String ad = p.getFileName().toString();
                    if (ad.startsWith("thumb-") && ad.endsWith(".tmp")) {
                        tmpKaldi = true;
                        break;
                    }
                }
            }
        }
        assertThat(tmpKaldi).isFalse();
    }

    @Test
    void esZamanliCagrilardaUretilenKopyaGecerliVeEnAzBiriBasarili() throws Exception {
        Path original = writePng("1/foto.png", 1600, 1200);
        int isParcacigi = 8;
        CountDownLatch baslangic = new CountDownLatch(1);
        CountDownLatch bitis = new CountDownLatch(isParcacigi);
        ExecutorService havuz = Executors.newFixedThreadPool(isParcacigi);
        List<Path> sonuclar = Collections.synchronizedList(new ArrayList<>());

        for (int i = 0; i < isParcacigi; i++) {
            havuz.submit(() -> {
                try {
                    baslangic.await();
                    Path p = service.thumbFor("1/foto.png", 480);
                    if (p != null) {
                        sonuclar.add(p);
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    bitis.countDown();
                }
            });
        }

        baslangic.countDown();
        assertThat(bitis.await(10, TimeUnit.SECONDS)).isTrue();
        havuz.shutdown();
        assertThat(havuz.awaitTermination(10, TimeUnit.SECONDS)).isTrue();

        assertThat(sonuclar).isNotEmpty();
        for (Path p : sonuclar) {
            BufferedImage okunan = ImageIO.read(p.toFile());
            assertThat(okunan).isNotNull();
            assertThat(okunan.getWidth()).isEqualTo(480);
        }
    }
}
