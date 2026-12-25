package com.bunyaminbanazili.berberrandevusistemi.billing;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

/** Testlerde zamanı elle ilerletmek için saat. */
public class TestClock extends Clock {

    private static final ZoneId ZONE = ZoneId.of("Europe/Istanbul");

    public volatile Instant now = Instant.now();

    public void set(LocalDateTime t) {
        this.now = t.atZone(ZONE).toInstant();
    }

    @Override
    public ZoneId getZone() {
        return ZONE;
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
