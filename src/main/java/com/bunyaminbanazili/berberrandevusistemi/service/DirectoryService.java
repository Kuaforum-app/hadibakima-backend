package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessRepository;
import com.bunyaminbanazili.berberrandevusistemi.response.PublicBusinessListItem;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Collator;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Web ana sayfasındaki "anlaşmalı işletmeler" listesi (T8).
 *
 * <p>Listede yalnız yayında, aktif ve aboneliği/denemesi süren işletmeler görünür.
 * {@code app.directory.paid-only=true} yapılınca deneme sürümündekiler de çıkar (yalnız ödeme yapanlar).
 * 11 Kasım kararı: şimdilik herkes görünsün (false).</p>
 */
@Service
public class DirectoryService {

    private static final Collator TR = Collator.getInstance(Locale.forLanguageTag("tr-TR"));

    private final BusinessRepository businessRepository;
    private final Clock clock;
    private final boolean paidOnly;

    public DirectoryService(BusinessRepository businessRepository, Clock clock,
                            @Value("${app.directory.paid-only:false}") boolean paidOnly) {
        this.businessRepository = businessRepository;
        this.clock = clock;
        this.paidOnly = paidOnly;
    }

    @Transactional(readOnly = true)
    public List<PublicBusinessListItem> list() {
        LocalDate today = LocalDate.now(clock);
        return businessRepository.findByActiveTrueAndPublishedTrueOrderByIdAsc().stream()
                .filter(b -> b.isOpenForBooking(today))
                .filter(b -> !paidOnly || !b.isTrial())
                .sorted(Comparator.comparing(Business::getName, TR))
                .map(b -> new PublicBusinessListItem(b.getName(), b.getSlug(), b.getAvatarUrl(),
                        b.getCoverImageUrl(), b.getAddress(), b.getLatitude(), b.getLongitude(), b.getCategory(), b.getAudience()))
                .toList();
    }
}
