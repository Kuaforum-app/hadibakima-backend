package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.enums.BusinessAudience;
import com.bunyaminbanazili.berberrandevusistemi.enums.BusinessCategory;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessRepository;
import com.bunyaminbanazili.berberrandevusistemi.response.PublicBusinessListItem;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Transactional
class DirectoryServiceTest {

    private static final ZoneId TR = ZoneId.of("Europe/Istanbul");
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-11T09:00:00Z"), TR);
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 11);

    @Autowired
    private BusinessRepository repo;

    private Business createBusiness(String name, boolean trial, LocalDate subscriptionEndsAt, boolean active, boolean published) {
        Business b = new Business();
        b.setName(name);
        b.setSlug(name.toLowerCase().replace(' ', '-') + "-" + System.nanoTime());
        b.setTrial(trial);
        b.setActive(active);
        b.setPublished(published);
        b.setSubscriptionEndsAt(subscriptionEndsAt);
        b.setWorkStartTime(java.time.LocalTime.of(9, 0));
        b.setWorkEndTime(java.time.LocalTime.of(19, 0));
        b.setClosedDays(Set.of());
        b.setPhoneNumber("+905551234567");
        b.setAddress("Test Adres");
        b.setCategory(BusinessCategory.KUAFOR);
        b.setAudience(BusinessAudience.KARMA);
        b.setBio("Test bio");
        return repo.saveAndFlush(b);
    }

    private List<PublicBusinessListItem> callList(boolean paidOnly) {
        return new DirectoryService(repo, CLOCK, paidOnly).list();
    }

    @Test
    void aboneligiBitenListedeGorunmez() {
        Business aktif = createBusiness("Acik", false, TODAY.plusDays(30), true, true);
        Business bitmis = createBusiness("Bitmis", false, TODAY.minusDays(1), true, true);
        Set<String> savedSlugs = Set.of(aktif.getSlug(), bitmis.getSlug());

        List<PublicBusinessListItem> list = callList(false).stream()
                .filter(i -> savedSlugs.contains(i.slug()))
                .toList();

        assertThat(list).extracting(PublicBusinessListItem::name).containsExactly("Acik");
    }

    @Test
    void varsayilandaDenemedekilerDeGorunur() {
        Business odeyen = createBusiness("Odeyen", false, TODAY.plusDays(300), true, true);
        Business deneme = createBusiness("Deneme", true, TODAY.plusDays(10), true, true);
        Set<String> savedSlugs = Set.of(odeyen.getSlug(), deneme.getSlug());

        List<PublicBusinessListItem> list = callList(false).stream()
                .filter(i -> savedSlugs.contains(i.slug()))
                .toList();

        assertThat(list).hasSize(2);
    }

    @Test
    void yalnizOdeyenlerAcikkenDenemedekilerCikar() {
        Business odeyen = createBusiness("Odeyen", false, TODAY.plusDays(300), true, true);
        Business deneme = createBusiness("Deneme", true, TODAY.plusDays(10), true, true);
        Set<String> savedSlugs = Set.of(odeyen.getSlug(), deneme.getSlug());

        List<PublicBusinessListItem> list = callList(true).stream()
                .filter(i -> savedSlugs.contains(i.slug()))
                .toList();

        assertThat(list).extracting(PublicBusinessListItem::name).containsExactly("Odeyen");
    }

    @Test
    void turkceAlfabeyeGoreSiralanir() {
        Business zirve = createBusiness("Zirve", false, TODAY.plusDays(30), true, true);
        Business cinar = createBusiness("Çınar", false, TODAY.plusDays(30), true, true);
        Business cem = createBusiness("Cem", false, TODAY.plusDays(30), true, true);
        Set<String> savedSlugs = Set.of(zirve.getSlug(), cinar.getSlug(), cem.getSlug());

        List<PublicBusinessListItem> list = callList(false).stream()
                .filter(i -> savedSlugs.contains(i.slug()))
                .toList();

        assertThat(list).extracting(PublicBusinessListItem::name).containsExactly("Cem", "Çınar", "Zirve");
    }

    @Test
    void pasifVeYayindaOlmayanGorunmez() {
        Business aktifYayinda = createBusiness("Aktif Yayinda", false, TODAY.plusDays(30), true, true);
        Business pasif = createBusiness("Pasif", false, TODAY.plusDays(30), false, true);
        Business yayindaOlmayan = createBusiness("Yayinda Olmayan", false, TODAY.plusDays(30), true, false);
        Set<String> savedSlugs = Set.of(aktifYayinda.getSlug(), pasif.getSlug(), yayindaOlmayan.getSlug());

        List<PublicBusinessListItem> list = callList(false).stream()
                .filter(i -> savedSlugs.contains(i.slug()))
                .toList();

        assertThat(list).extracting(PublicBusinessListItem::name).containsExactly("Aktif Yayinda");
    }
}
