package com.bunyaminbanazili.berberrandevusistemi.notification.whatsapp;

import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.entity.SaloonService;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.Month;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CustomerMessageSenderFormatTest {

    private static final LocalDateTime SUAN = LocalDateTime.of(2035, Month.MARCH, 5, 9, 0);

    private static Appointment randevu(String ad, LocalDateTime baslangic, List<SaloonService> hizmetler) {
        Appointment a = new Appointment();
        a.setCustomerName(ad);
        a.setStartTime(baslangic);
        a.setServices(hizmetler);
        return a;
    }

    private static SaloonService hizmet(String ad) {
        SaloonService s = new SaloonService();
        s.setName(ad);
        return s;
    }

    @Test
    void whenBiçimleri() {
        // aynı gün 15:00
        Appointment bugun = randevu("x", LocalDateTime.of(2035, Month.MARCH, 5, 15, 0), List.of());
        assertThat(CustomerMessageSender.when(bugun.getStartTime(), SUAN)).isEqualTo("bugün 15:00");

        // ertesi gün 15:00
        Appointment yarin = randevu("x", LocalDateTime.of(2035, Month.MARCH, 6, 15, 0), List.of());
        assertThat(CustomerMessageSender.when(yarin.getStartTime(), SUAN)).isEqualTo("yarın 15:00");

        // 2035-03-12 Pazartesi 15:30
        Appointment gun = randevu("x", LocalDateTime.of(2035, Month.MARCH, 12, 15, 30), List.of());
        assertThat(CustomerMessageSender.when(gun.getStartTime(), SUAN)).isEqualTo("12 Mart Pazartesi 15:30");
    }

    @Test
    void firstNameBiçimi() {
        Appointment a1 = randevu("Mehmet Kaya", null, null);
        assertThat(CustomerMessageSender.firstName(a1)).isEqualTo("Mehmet");

        Appointment a2 = randevu("  Ayse  ", null, null);
        assertThat(CustomerMessageSender.firstName(a2)).isEqualTo("Ayse");

        Appointment a3 = randevu(null, null, null);
        assertThat(CustomerMessageSender.firstName(a3)).isEqualTo("değerli müşterimiz");

        Appointment a4 = randevu("   ", null, null);
        assertThat(CustomerMessageSender.firstName(a4)).isEqualTo("değerli müşterimiz");
    }

    @Test
    void servicesBiçimi() {
        Appointment bos = randevu("x", null, List.of());
        assertThat(CustomerMessageSender.services(bos)).isEqualTo("randevu");

        SaloonService s1 = hizmet("Saç kesimi");
        SaloonService s2 = hizmet("Sakal");
        Appointment iki = randevu("x", null, List.of(s1, s2));
        assertThat(CustomerMessageSender.services(iki)).isEqualTo("Saç kesimi, Sakal");

        SaloonService bosAd = hizmet("   ");
        Appointment karisik = randevu("x", null, List.of(s1, bosAd, s2));
        assertThat(CustomerMessageSender.services(karisik)).isEqualTo("Saç kesimi, Sakal");
    }
}
