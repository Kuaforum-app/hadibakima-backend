package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessRepository;
import com.bunyaminbanazili.berberrandevusistemi.response.PublicBusinessListItem;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** T8: web ana sayfası işletme listesi. */
class DirectoryServiceTest {

    private static final ZoneId TR = ZoneId.of("Europe/Istanbul");
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 11);

    private BusinessRepository repo;
    private Clock clock;

    @BeforeEach
    void setUp() {
        repo = mock(BusinessRepository.class);
        clock = Clock.fixed(Instant.parse("2026-11-11T09:00:00Z"), TR);
    }

    private static Business biz(String name, boolean trial, LocalDate endsAt) {
        Business b = new Business();
        b.setName(name);
        b.setSlug(name.toLowerCase().replace(' ', '-'));
        b.setTrial(trial);
        b.setActive(true);
        b.setPublished(true);
        b.setSubscriptionEndsAt(endsAt);
        return b;
    }

    @Test
    void aboneligiBitenListedeGorunmez() {
        when(repo.findByActiveTrueAndPublishedTrueOrderByIdAsc()).thenReturn(List.of(
                biz("Acik", false, TODAY.plusDays(30)),
                biz("Bitmis", false, TODAY.minusDays(1))));

        List<PublicBusinessListItem> list = new DirectoryService(repo, clock, false).list();

        assertThat(list).extracting(PublicBusinessListItem::name).containsExactly("Acik");
    }

    @Test
    void varsayilandaDenemedekilerDeGorunur() {
        when(repo.findByActiveTrueAndPublishedTrueOrderByIdAsc()).thenReturn(List.of(
                biz("Odeyen", false, TODAY.plusDays(300)),
                biz("Deneme", true, TODAY.plusDays(10))));

        assertThat(new DirectoryService(repo, clock, false).list()).hasSize(2);
    }

    @Test
    void yalnizOdeyenlerAcikkenDenemedekilerCikar() {
        when(repo.findByActiveTrueAndPublishedTrueOrderByIdAsc()).thenReturn(List.of(
                biz("Odeyen", false, TODAY.plusDays(300)),
                biz("Deneme", true, TODAY.plusDays(10))));

        List<PublicBusinessListItem> list = new DirectoryService(repo, clock, true).list();

        assertThat(list).extracting(PublicBusinessListItem::name).containsExactly("Odeyen");
    }

    @Test
    void turkceAlfabeyeGoreSiralanir() {
        when(repo.findByActiveTrueAndPublishedTrueOrderByIdAsc()).thenReturn(List.of(
                biz("Zirve", false, TODAY.plusDays(30)),
                biz("Çınar", false, TODAY.plusDays(30)),
                biz("Cem", false, TODAY.plusDays(30))));

        assertThat(new DirectoryService(repo, clock, false).list())
                .extracting(PublicBusinessListItem::name).containsExactly("Cem", "Çınar", "Zirve");
    }
}
