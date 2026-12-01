package com.bunyaminbanazili.berberrandevusistemi;

import com.bunyaminbanazili.berberrandevusistemi.exception.TooManyRequestsException;
import com.bunyaminbanazili.berberrandevusistemi.service.BookingFloodGuard;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BookingFloodGuardTest {

    private static final Instant BASE = Instant.parse("2024-01-01T00:00:00Z");

    private static final class MutableClock extends Clock {
        private Instant instant;
        private final ZoneId zone;

        MutableClock(Instant instant, ZoneId zone) {
            this.instant = instant;
            this.zone = zone;
        }

        void advance(Duration d) {
            this.instant = this.instant.plus(d);
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return new MutableClock(instant, zone);
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }

    private static BookingFloodGuard newGuard(int maxPerHour, Clock clock) {
        return new BookingFloodGuard(maxPerHour, clock);
    }

    @Test
    void ayniIsletmeIcinMaxPerHourKadarCheckGecerSonrasiException() {
        MutableClock clock = new MutableClock(BASE, ZoneOffset.UTC);
        BookingFloodGuard guard = newGuard(3, clock);

        guard.check(1L);
        guard.check(1L);
        guard.check(1L);

        assertThatThrownBy(() -> guard.check(1L))
                .isInstanceOf(TooManyRequestsException.class)
                .hasMessageContaining("çok fazla randevu isteği alıyor");
    }

    @Test
    void baskaIsletmeEtkilenmez() {
        MutableClock clock = new MutableClock(BASE, ZoneOffset.UTC);
        BookingFloodGuard guard = newGuard(2, clock);

        guard.check(1L);
        guard.check(1L);

        assertThatThrownBy(() -> guard.check(1L))
                .isInstanceOf(TooManyRequestsException.class);

        guard.check(2L);
        guard.check(2L);

        assertThatThrownBy(() -> guard.check(2L))
                .isInstanceOf(TooManyRequestsException.class);
    }

    @Test
    void saat61DakikaSonraTekrarGecer() {
        MutableClock clock = new MutableClock(BASE, ZoneOffset.UTC);
        BookingFloodGuard guard = newGuard(2, clock);

        guard.check(1L);
        guard.check(1L);

        assertThatThrownBy(() -> guard.check(1L))
                .isInstanceOf(TooManyRequestsException.class);

        clock.advance(Duration.ofMinutes(61));

        guard.check(1L);
        guard.check(1L);

        assertThatThrownBy(() -> guard.check(1L))
                .isInstanceOf(TooManyRequestsException.class);
    }
}
