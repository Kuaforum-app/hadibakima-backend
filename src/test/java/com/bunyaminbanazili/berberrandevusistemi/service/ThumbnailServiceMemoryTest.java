package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ThumbnailServiceMemoryTest {

    @TempDir
    Path tempDir;

    private ThumbnailService createService() {
        AppProperties props = org.mockito.Mockito.mock(AppProperties.class);
        org.mockito.Mockito.when(props.uploadDir()).thenReturn(tempDir.toString());
        return new ThumbnailService(props);
    }

    private void writeImage(Path file, int width, int height) throws Exception {
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        ImageIO.write(img, "jpg", file.toFile());
    }

    @Test
    void thumbFor_largeImage_returnsThumbnailWithCorrectWidth() throws Exception {
        Path uploads = tempDir.resolve("3");
        Files.createDirectories(uploads);
        Path original = uploads.resolve("a.jpg");
        writeImage(original, 4000, 3000);

        ThumbnailService service = createService();
        Path thumb = service.thumbFor("3/a.jpg", 320);

        assertNotNull(thumb);
        assertTrue(Files.isRegularFile(thumb));
        BufferedImage result = ImageIO.read(thumb.toFile());
        assertNotNull(result);
        assertEquals(320, result.getWidth());
    }

    @Test
    void thumbFor_smallImage_returnsOriginalPath() throws Exception {
        Path uploads = tempDir.resolve("3");
        Files.createDirectories(uploads);
        Path original = uploads.resolve("k.jpg");
        writeImage(original, 200, 100);

        ThumbnailService service = createService();
        Path result = service.thumbFor("3/k.jpg", 320);

        assertNotNull(result);
        assertEquals(original, result);
    }

    @Test
    void thumbFor_secondCall_returnsSamePath() throws Exception {
        Path uploads = tempDir.resolve("3");
        Files.createDirectories(uploads);
        Path original = uploads.resolve("a.jpg");
        writeImage(original, 4000, 3000);

        ThumbnailService service = createService();
        Path first = service.thumbFor("3/a.jpg", 320);
        Path second = service.thumbFor("3/a.jpg", 320);

        assertNotNull(first);
        assertNotNull(second);
        assertEquals(first, second);
    }
}
