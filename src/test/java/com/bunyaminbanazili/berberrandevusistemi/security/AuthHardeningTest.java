package com.bunyaminbanazili.berberrandevusistemi.security;

import com.bunyaminbanazili.berberrandevusistemi.util.PasswordPolicy;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class AuthHardeningTest {

    @Test
    void baskaHesabin_sameStaffId_returnsFalse() {
        JwtTokenProvider.TokenInfo info = new JwtTokenProvider.TokenInfo("a@b.com", Instant.now(), 5L);
        CustomUserDetails user = new CustomUserDetails(5L, 1L, "a@b.com", "pass", CustomUserDetails.STAFF, true);
        assertFalse(JwtTokenProvider.baskaHesabin(info, user));
    }

    @Test
    void baskaHesabin_differentStaffId_returnsTrue() {
        JwtTokenProvider.TokenInfo info = new JwtTokenProvider.TokenInfo("a@b.com", Instant.now(), 5L);
        CustomUserDetails user = new CustomUserDetails(6L, 1L, "a@b.com", "pass", CustomUserDetails.STAFF, true);
        assertTrue(JwtTokenProvider.baskaHesabin(info, user));
    }

    @Test
    void baskaHesabin_bothNullAdmin_returnsFalse() {
        JwtTokenProvider.TokenInfo info = new JwtTokenProvider.TokenInfo("admin@test.com", Instant.now(), null);
        CustomUserDetails user = new CustomUserDetails(null, null, "admin@test.com", "pass", CustomUserDetails.ADMIN, true);
        assertFalse(JwtTokenProvider.baskaHesabin(info, user));
    }

    @Test
    void passwordPolicy_turkishCharsOver72Bytes_returnsError() {
        // 38 'ğ' karakteri + "1a" = 38*2 + 2 = 78 bayt > 72
        String pw = "ğğğğğğğğğğğğğğğğğğğğğğğğğğğğğğğğğğğğğ1a";
        String problem = PasswordPolicy.problem(pw);
        assertNotNull(problem);
        assertTrue(problem.contains("çok uzun"));
    }

    @Test
    void passwordPolicy_validPassword_returnsNull() {
        String pw = "guclu-sifre-1x7";
        assertNull(PasswordPolicy.problem(pw));
    }
}
