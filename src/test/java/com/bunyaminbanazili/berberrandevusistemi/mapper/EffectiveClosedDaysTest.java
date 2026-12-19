package com.bunyaminbanazili.berberrandevusistemi.mapper;

import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class EffectiveClosedDaysTest {

    @Test
    void tekPersonelIzinliGunuIsletmeKapaliGunlerineEklenir() {
        Business b = new Business();
        b.setClosedDays(Set.of(2));
        Staff s = new Staff();
        s.setOffDays(Set.of(7));

        Set<Integer> result = DtoMapper.effectiveClosedDays(b, List.of(s));

        assertThat(result).containsExactlyInAnyOrder(2, 7);
    }

    @Test
    void birPersonelCalisiyorsaGunKapanmaz() {
        Business b = new Business();
        b.setClosedDays(Set.of(2));
        Staff s1 = new Staff();
        s1.setOffDays(Set.of(7));
        Staff s2 = new Staff();
        s2.setOffDays(Set.of());

        Set<Integer> result = DtoMapper.effectiveClosedDays(b, List.of(s1, s2));

        assertThat(result).containsExactlyInAnyOrder(2);
    }

    @Test
    void personelYoksaYalnizIsletmeKapaliGunleriDoner() {
        Business b = new Business();
        b.setClosedDays(Set.of(2));

        Set<Integer> result = DtoMapper.effectiveClosedDays(b, List.of());

        assertThat(result).containsExactlyInAnyOrder(2);
    }
}
