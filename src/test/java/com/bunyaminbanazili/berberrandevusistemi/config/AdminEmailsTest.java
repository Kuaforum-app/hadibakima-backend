package com.bunyaminbanazili.berberrandevusistemi.config;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** ADMIN_EMAIL virgülle birden fazla yönetici adresi alabilir (29 Kasım). */
class AdminEmailsTest {

    @Test
    void isAdminEmail_matchesEachCommaSeparatedAddress() {
        AppProperties.Admin admin = new AppProperties.Admin(" is@firma.com , Kisi@Gmail.com,", "guclu-sifre-12");

        assertThat(admin.isAdminEmail("is@firma.com")).isTrue();
        assertThat(admin.isAdminEmail("kisi@gmail.com ")).isTrue();
        assertThat(admin.isAdminEmail("baska@gmail.com")).isFalse();
        assertThat(admin.isAdminEmail("")).isFalse();
        assertThat(admin.isAdminEmail(null)).isFalse();
        assertThat(new AppProperties.Admin(null, "x").isAdminEmail("is@firma.com")).isFalse();
    }
}
