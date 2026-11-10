package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ThumbnailServiceTest {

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
    void izinliGenisliklerKabulEdilirIzinsizlerReddedilir() {
        assertThat(ThumbnailService.allowed(160)).isTrue();
        assertThat(ThumbnailService.allowed(320)).isTrue();
        assertThat(ThumbnailService.allowed(480)).isTrue();
        assertThat(ThumbnailService.allowed(800)).isTrue();
        assertThat(ThumbnailService.allowed(100)).isFalse();
        assertThat(ThumbnailService.allowed(0)).isFalse();
        assertThat(ThumbnailService.allowed(-1)).isFalse();
    }

    @Test
    void buyukResimIcin320GenisligindeKucukKopyaUretilir() throws Exception {
        writePng("1/foto.png", 1000, 600);
        Path thumb = service.thumbFor("1/foto.png", 320);
        assertThat(thumb).isNotNull();
        assertThat(Files.isRegularFile(thumb)).isTrue();
        BufferedImage read = ImageIO.read(thumb.toFile());
        assertThat(read.getWidth()).isEqualTo(320);
    }

    @Test
    void ayniCagriOnbellektenAyniYoluDonerVeDosyaDegismez() throws Exception {
        writePng("1/foto.png", 1000, 600);
        Path first = service.thumbFor("1/foto.png", 320);
        assertThat(first).isNotNull();
        long mtime = Files.getLastModifiedTime(first).toMillis();
        Path second = service.thumbFor("1/foto.png", 320);
        assertThat(second).isEqualTo(first);
        assertThat(Files.getLastModifiedTime(second).toMillis()).isEqualTo(mtime);
    }

    @Test
    void kucukResimBuyutulmezOrijinalYolDoner() throws Exception {
        Path original = writePng("1/kucuk.png", 200, 100);
        Path result = service.thumbFor("1/kucuk.png", 320);
        assertThat(result).isEqualTo(original.toAbsolutePath().normalize());
        BufferedImage read = ImageIO.read(result.toFile());
        assertThat(read.getWidth()).isEqualTo(200);
    }

    @Test
    void pikselSiniriniAsanResimIcinNullDoner() throws Exception {
        writePng("1/dev.png", 12001, 1);
        assertThat(service.thumbFor("1/dev.png", 320)).isNull();
    }

    @Test
    void olmayanDosyaIcinNullDoner() {
        assertThat(service.thumbFor("1/yok.png", 320)).isNull();
    }

    @Test
    void kokDisinaCikanYolIcinNullDoner() {
        assertThat(service.thumbFor("../x.png", 320)).isNull();
    }

    @Test
    void resimOlmayanDosyaIcinNullDoner() throws Exception {
        Path p = dir.resolve("1/sahte.png");
        Files.createDirectories(p.getParent());
        Files.writeString(p, "bu bir resim degil");
        assertThat(service.thumbFor("1/sahte.png", 320)).isNull();
    }
}
