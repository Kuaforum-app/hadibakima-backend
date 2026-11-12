package com.bunyaminbanazili.berberrandevusistemi.util;

import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.SaloonService;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** T10: "Başka saat seç" linki aynı hizmetleri (ve seçildiyse personeli) taşır. */
class RebookLinkTest {

    private static Appointment appt(boolean staffAssigned, Long... serviceIds) {
        Business b = new Business();
        b.setSlug("usta-berber");
        Staff st = new Staff();
        st.setId(7L);
        List<SaloonService> list = new ArrayList<>();
        for (Long id : serviceIds) {
            SaloonService s = new SaloonService();
            s.setId(id);
            list.add(s);
        }
        Appointment a = new Appointment();
        a.setBusiness(b);
        a.setStaff(st);
        a.setServices(list);
        a.setStaffAssigned(staffAssigned);
        return a;
    }

    @Test
    void hizmetlerVePersonelTasinir() {
        assertThat(RebookLink.path(appt(true, 1L, 2L))).isEqualTo("/b/usta-berber?s=1,2&p=7");
    }

    @Test
    void farkEtmezIsteginindePersonelYok() {
        assertThat(RebookLink.path(appt(false, 3L))).isEqualTo("/b/usta-berber?s=3");
    }

    @Test
    void hizmetYoksaYalnizIsletmeSayfasi() {
        assertThat(RebookLink.path(appt(false))).isEqualTo("/b/usta-berber");
    }

    @Test
    void hizmetYokPersonelVar() {
        assertThat(RebookLink.path(appt(true))).isEqualTo("/b/usta-berber?p=7");
    }
}
