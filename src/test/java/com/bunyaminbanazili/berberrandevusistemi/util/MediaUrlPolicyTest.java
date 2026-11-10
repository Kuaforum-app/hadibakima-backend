package com.bunyaminbanazili.berberrandevusistemi.util;

import com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MediaUrlPolicyTest {

    private static final String OWN = "/uploads/3/0b9c1f0e-1111-4222-8333-444455556666.jpg";

    @Test
    void kendiDosyasiKabulBaskasininkiRet() {
        assertThat(MediaUrlPolicy.isOwnUpload(3L, OWN)).isTrue();
        assertThat(MediaUrlPolicy.isOwnUpload(9L, OWN)).isFalse();
        assertThat(MediaUrlPolicy.isOwnUpload(3L, "/uploads/3/../9/x.jpg")).isFalse();
        assertThat(MediaUrlPolicy.isOwnUpload(3L, "/uploads/3/.thumbs/x-480.jpg")).isFalse();
        assertThat(MediaUrlPolicy.isOwnUpload(3L, "/uploads/33/x.jpg")).isFalse();
        assertThat(MediaUrlPolicy.isOwnUpload(3L, "/uploads/3/x.jpg?a=1")).isFalse();
        assertThat(MediaUrlPolicy.isOwnUpload(3L, "https://evil.example/uploads/3/x.jpg")).isFalse();
        assertThat(MediaUrlPolicy.isOwnUpload(3L, null)).isFalse();
    }

    @Test
    void tekAdres() {
        assertThat(MediaUrlPolicy.requireMedia(3L, OWN, null)).isEqualTo(OWN);
        assertThat(MediaUrlPolicy.requireMedia(3L, "  ", OWN)).isNull();
        // Önceden kayıtlı dış adres değişmeden geri gönderilebilir
        String eski = "https://images.example/a.jpg";
        assertThat(MediaUrlPolicy.requireMedia(3L, eski, eski)).isEqualTo(eski);
        assertThatThrownBy(() -> MediaUrlPolicy.requireMedia(3L, eski, null)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> MediaUrlPolicy.requireMedia(3L, "/uploads/9/x.jpg", OWN)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void liste() {
        String eski = "https://images.example/a.jpg";
        assertThat(MediaUrlPolicy.requireMediaList(3L, List.of(eski, OWN, OWN), List.of(eski), 5, "Fotoğraf sayısı"))
                .containsExactly(eski, OWN);
        assertThatThrownBy(() -> MediaUrlPolicy.requireMediaList(3L, List.of("/uploads/9/x.jpg"), List.of(), 5, "Fotoğraf sayısı"))
                .isInstanceOf(BadRequestException.class);
        List<String> cok = new ArrayList<>();
        for (int i = 0; i < 6; i++) cok.add("/uploads/3/f" + i + ".jpg");
        assertThatThrownBy(() -> MediaUrlPolicy.requireMediaList(3L, cok, List.of(), 5, "Fotoğraf sayısı"))
                .isInstanceOf(BadRequestException.class).hasMessageContaining("en fazla 5");
    }

    @Test
    void instagram() {
        assertThat(MediaUrlPolicy.requireInstagram("")).isNull();
        assertThat(MediaUrlPolicy.requireInstagram("https://instagram.com/ustaberber")).isEqualTo("https://instagram.com/ustaberber");
        assertThat(MediaUrlPolicy.requireInstagram("https://www.instagram.com/usta.berber/?igsh=abc")).isEqualTo("https://instagram.com/usta.berber");
        assertThat(MediaUrlPolicy.requireInstagram("@usta_berber")).isEqualTo("https://instagram.com/usta_berber");
        assertThat(MediaUrlPolicy.requireInstagram("instagram.com/usta")).isEqualTo("https://instagram.com/usta");
        for (String kotu : List.of("javascript:alert(1)", "https://instagram.com.evil.com/x", "https://evil.com/instagram.com/x",
                "https://instagram.com/a/b", "ad soyad")) {
            assertThatThrownBy(() -> MediaUrlPolicy.requireInstagram(kotu)).as(kotu).isInstanceOf(BadRequestException.class);
        }
    }
}
