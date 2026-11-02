package com.bunyaminbanazili.berberrandevusistemi.util;

import com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Şifre kuralları ve telefon biçimi (Spring gerekmez, hızlı). */
class PolicyTest {

    @Test
    void weakPasswordsAreRejected() {
        for (String weak : new String[]{"12345678", "abcdefgh", "ABCDEFGH", "kisa1", "password1", "Sifre123", "berber123",
                "aaaa1bcd", "ali12345", "x98765yz", "qwerty123"}) {
            assertThat(PasswordPolicy.problem(weak)).as(weak).isNotNull();
        }
    }

    @Test
    void reasonablePasswordsAreAccepted() {
        for (String ok : new String[]{"yeni-sifre-123", "Makas2026!", "kadikoy34berber", "Çay7bardak", "smoke-sifre-1"}) {
            assertThat(PasswordPolicy.problem(ok)).as(ok).isNull();
        }
    }

    @Test
    void turkishMobilesAreNormalized() {
        assertThat(PhoneUtil.normalize("553 180 41 87")).isEqualTo("5531804187");
        assertThat(PhoneUtil.normalize("+90 553 180 41 87")).isEqualTo("5531804187");
        assertThat(PhoneUtil.normalize("0553 180 41 87")).isEqualTo("5531804187");
        assertThat(PhoneUtil.normalize("0090 553 180 41 87")).isEqualTo("5531804187");
        assertThatThrownBy(() -> PhoneUtil.normalize("+90 216 123 45 67")).isInstanceOf(BadRequestException.class);
    }

    @Test
    void foreignNumbersKeepCountryCode() {
        assertThat(PhoneUtil.normalize("+49 151 2345 6789")).isEqualTo("+4915123456789");
        assertThat(PhoneUtil.normalize("0044 7911 123456")).isEqualTo("+447911123456");
        assertThat(PhoneUtil.isTurkish("+4915123456789")).isFalse();
        assertThat(PhoneUtil.isTurkish("5531804187")).isTrue();
        assertThatThrownBy(() -> PhoneUtil.normalize("+49 12")).isInstanceOf(BadRequestException.class);
    }
}
