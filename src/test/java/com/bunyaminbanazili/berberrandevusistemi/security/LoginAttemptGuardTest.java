package com.bunyaminbanazili.berberrandevusistemi.security;

import com.bunyaminbanazili.berberrandevusistemi.exception.TooManyRequestsException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LoginAttemptGuardTest {

    /** İleri alınabilen saat: aynı guard nesnesi zamanın geçtiğini görsün. */
    static final class MovableClock extends Clock {
        private Instant now;
        MovableClock(Instant start) { this.now = start; }
        void advance(Duration d) { now = now.plus(d); }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    private static final String EMAIL = "test@example.com";

    private MovableClock clock;
    private LoginAttemptGuard guard;

    @BeforeEach
    void setUp() {
        clock = new MovableClock(Instant.parse("2026-01-15T10:00:00Z"));
        guard = new LoginAttemptGuard(clock, true);
    }

    private void fail(int times, String email) {
        for (int i = 0; i < times; i++) {
            guard.checkAllowed(email);
            guard.recordFailure(email);
        }
    }

    @Test
    void dortHataSonrasiHalaIzinVar() {
        fail(4, EMAIL);
        assertThatCode(() -> guard.checkAllowed(EMAIL)).doesNotThrowAnyException();
    }

    @Test
    void besinciHataHesabiKilitler() {
        fail(5, EMAIL);
        assertThatThrownBy(() -> guard.checkAllowed(EMAIL))
                .isInstanceOf(TooManyRequestsException.class)
                .hasMessageContaining("15 dakika sonra tekrar dene");
    }

    @Test
    void kilit15DakikaSonraAcilir() {
        fail(5, EMAIL);
        clock.advance(Duration.ofMinutes(14));
        assertThatThrownBy(() -> guard.checkAllowed(EMAIL))
                .isInstanceOf(TooManyRequestsException.class)
                .hasMessageContaining("1 dakika");
        clock.advance(Duration.ofMinutes(1).plusSeconds(1));
        assertThatCode(() -> guard.checkAllowed(EMAIL)).doesNotThrowAnyException();
    }

    @Test
    void kilitAcilincaSayacSifirdanBaslar() {
        fail(5, EMAIL);
        clock.advance(Duration.ofMinutes(16));
        fail(4, EMAIL);
        assertThatCode(() -> guard.checkAllowed(EMAIL)).doesNotThrowAnyException();
    }

    @Test
    void basariliGirisSayaciSifirlar() {
        fail(4, EMAIL);
        guard.recordSuccess(EMAIL);
        fail(4, EMAIL);
        assertThatCode(() -> guard.checkAllowed(EMAIL)).doesNotThrowAnyException();
    }

    @Test
    void eskiHatalarPencereDisindaSayilmaz() {
        fail(4, EMAIL);
        clock.advance(Duration.ofMinutes(15).plusSeconds(1));
        fail(4, EMAIL);
        assertThatCode(() -> guard.checkAllowed(EMAIL)).doesNotThrowAnyException();
    }

    @Test
    void buyukKucukHarfAyniHesap() {
        fail(5, "  Test@Example.COM ");
        assertThatThrownBy(() -> guard.checkAllowed(EMAIL))
                .isInstanceOf(TooManyRequestsException.class);
    }

    @Test
    void baskaHesapEtkilenmez() {
        fail(5, EMAIL);
        assertThatCode(() -> guard.checkAllowed("baska@example.com")).doesNotThrowAnyException();
    }

    @Test
    void kapaliykenHicKilitlemez() {
        LoginAttemptGuard kapali = new LoginAttemptGuard(clock, false);
        for (int i = 0; i < 10; i++) {
            kapali.checkAllowed(EMAIL);
            kapali.recordFailure(EMAIL);
        }
        assertThatCode(() -> kapali.checkAllowed(EMAIL)).doesNotThrowAnyException();
    }
}
