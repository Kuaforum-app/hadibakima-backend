package com.bunyaminbanazili.berberrandevusistemi.ratelimit;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RateLimiterTest {

    /** Elle ileri sarılabilen saat. */
    static class MutableClock extends Clock {
        Instant now = Instant.parse("2026-11-04T08:00:00Z");

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @Test
    void allowsUpToLimitThenBlocksUntilWindowEnds() {
        MutableClock clock = new MutableClock();
        RateLimiter limiter = new RateLimiter(clock);
        RateLimiter.Rule rule = RateLimiter.Rule.parse("3/5");

        for (int i = 0; i < 3; i++) assertThat(limiter.check("login|1.2.3.4", rule).allowed()).isTrue();
        RateLimiter.Decision blocked = limiter.check("login|1.2.3.4", rule);
        assertThat(blocked.allowed()).isFalse();
        assertThat(blocked.retryAfterSeconds()).isEqualTo(300);

        // Başka IP etkilenmez
        assertThat(limiter.check("login|5.6.7.8", rule).allowed()).isTrue();

        clock.now = clock.now.plus(Duration.ofMinutes(4));
        RateLimiter.Decision still = limiter.check("login|1.2.3.4", rule);
        assertThat(still.allowed()).isFalse();
        assertThat(still.retryAfterSeconds()).isEqualTo(60);

        clock.now = clock.now.plus(Duration.ofMinutes(1));
        assertThat(limiter.check("login|1.2.3.4", rule).allowed()).isTrue();
    }

    @Test
    void oldWindowsAreCleanedUp() {
        MutableClock clock = new MutableClock();
        RateLimiter limiter = new RateLimiter(clock);
        RateLimiter.Rule rule = RateLimiter.Rule.parse("10/1");
        for (int i = 0; i < 100; i++) limiter.check("public|10.0.0." + i, rule);
        assertThat(limiter.size()).isEqualTo(100);
        clock.now = clock.now.plus(Duration.ofHours(2));
        limiter.check("public|10.0.0.1", rule);
        assertThat(limiter.size()).isEqualTo(1);
    }

    @Test
    void parsesRuleSpec() {
        assertThat(RateLimiter.Rule.parse("10/5")).isEqualTo(new RateLimiter.Rule(10, 300_000));
        assertThat(RateLimiter.Rule.parse(" ")).isNull();
        assertThatThrownBy(() -> RateLimiter.Rule.parse("10")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RateLimiter.Rule.parse("0/5")).isInstanceOf(IllegalArgumentException.class);
    }
}
