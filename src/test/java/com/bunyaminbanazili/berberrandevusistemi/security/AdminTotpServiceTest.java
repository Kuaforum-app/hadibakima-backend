package com.bunyaminbanazili.berberrandevusistemi.security;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.*;

class AdminTotpServiceTest {

    @Test
    void rfc6238TestVector() {
        String base32Secret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ";
        Clock clock = Clock.fixed(Instant.ofEpochSecond(59), ZoneOffset.UTC);
        AdminTotpService service = new AdminTotpService(base32Secret, clock);

        assertTrue(service.enabled());
        assertTrue(service.verify("287082"));
    }

    @Test
    void replayAttackPrevention() {
        String base32Secret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ";
        Clock clock = Clock.fixed(Instant.ofEpochSecond(59), ZoneOffset.UTC);
        AdminTotpService service = new AdminTotpService(base32Secret, clock);

        assertTrue(service.verify("287082"));
        assertFalse(service.verify("287082"));
    }

    @Test
    void invalidCodes() {
        String base32Secret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ";
        Clock clock = Clock.fixed(Instant.ofEpochSecond(59), ZoneOffset.UTC);
        AdminTotpService service = new AdminTotpService(base32Secret, clock);

        assertFalse(service.verify("000000"));
        assertFalse(service.verify("12ab56"));
        assertFalse(service.verify(null));
    }

    @Test
    void disabledWhenSecretEmpty() {
        Clock clock = Clock.systemUTC();
        AdminTotpService service = new AdminTotpService("", clock);

        assertFalse(service.enabled());
        assertTrue(service.verify(null));
        assertTrue(service.verify(""));
        assertTrue(service.verify("123456"));
    }

    @Test
    void base32DecodeTestVector() {
        byte[] decoded = AdminTotpService.base32Decode("MZXW6===");
        byte[] expected = "foo".getBytes();
        assertArrayEquals(expected, decoded);
    }

    @Test
    void base32DecodeInvalidCharThrows() {
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> AdminTotpService.base32Decode("INVALID!"));
        assertEquals("ADMIN_TOTP_SECRET Base32 değil", ex.getMessage());
    }
}
