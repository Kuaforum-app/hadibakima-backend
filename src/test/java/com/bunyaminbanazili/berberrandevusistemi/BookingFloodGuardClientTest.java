package com.bunyaminbanazili.berberrandevusistemi;

import com.bunyaminbanazili.berberrandevusistemi.exception.TooManyRequestsException;
import com.bunyaminbanazili.berberrandevusistemi.service.BookingFloodGuard;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BookingFloodGuardClientTest {

    private static final Instant BASE = Instant.parse("2024-01-01T00:00:00Z");

    private static BookingFloodGuard newGuard(int maxPerHour, int maxPerClient) {
        return new BookingFloodGuard(maxPerHour, maxPerClient, Clock.fixed(BASE, ZoneOffset.UTC));
    }

    @Test
    void ayniIstekciSiniriAsincaReddedilirDigerIstekciGecer() {
        BookingFloodGuard guard = newGuard(5, 2);

        guard.check(1L, "A");
        guard.check(1L, "A");

        assertThatThrownBy(() -> guard.check(1L, "A"))
                .isInstanceOf(TooManyRequestsException.class)
                .hasMessageContaining("Kısa sürede çok fazla randevu isteği gönderdiniz");

        guard.check(1L, "B");
    }

    @Test
    void reddedilenIsteklerIsletmeToplaminiDoldurmaz() {
        BookingFloodGuard guard = newGuard(5, 2);

        guard.check(1L, "A");
        guard.check(1L, "A");
        assertThatThrownBy(() -> guard.check(1L, "A"))
                .isInstanceOf(TooManyRequestsException.class);
        assertThatThrownBy(() -> guard.check(1L, "A"))
                .isInstanceOf(TooManyRequestsException.class);

        // Reddedilenler sayilmadigi icin isletme toplami hala 2; 3 istek daha gecmeli.
        guard.check(1L, "B");
        guard.check(1L, "C");
        guard.check(1L, "D");

        assertThatThrownBy(() -> guard.check(1L, "E"))
                .isInstanceOf(TooManyRequestsException.class)
                .hasMessageContaining("çok fazla randevu isteği alıyor");
    }

    @Test
    void ayniIstekciBaskaIsletmeyeIstekAtabilir() {
        BookingFloodGuard guard = newGuard(5, 2);

        guard.check(1L, "A");
        guard.check(1L, "A");
        assertThatThrownBy(() -> guard.check(1L, "A"))
                .isInstanceOf(TooManyRequestsException.class);

        guard.check(2L, "A");
        guard.check(2L, "A");
        assertThatThrownBy(() -> guard.check(2L, "A"))
                .isInstanceOf(TooManyRequestsException.class);
    }
}
