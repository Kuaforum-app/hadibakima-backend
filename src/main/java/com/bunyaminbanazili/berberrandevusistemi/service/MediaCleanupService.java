package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** İşletme ve personel medya listelerinden çıkarılan dosyaların diskten silinmesini sağlar (KVKK). */
@Service
public class MediaCleanupService {

    private final FileStorageService files;

    public MediaCleanupService(FileStorageService files) {
        this.files = files;
    }

    /**
     * Aday URL'ler içinde, işletme ve personeller tarafından hâlâ kullanımda OLMAYANları
     * işlem commit'ten sonra diskten siler.
     */
    public void deleteIfUnused(Business business, Collection<String> candidates) {
        if (candidates == null || candidates.isEmpty()) {
            return;
        }

        Set<String> used = new HashSet<>();

        // İşletme medyaları
        addIfNotNull(used, business.getAvatarUrl());
        addIfNotNull(used, business.getCoverImageUrl());
        if (business.getGalleryImages() != null) {
            for (String url : business.getGalleryImages()) {
                addIfNotNull(used, url);
            }
        }
        if (business.getVideos() != null) {
            for (String url : business.getVideos()) {
                addIfNotNull(used, url);
            }
        }

        // Personel medyaları
        if (business.getStaff() != null) {
            for (Staff staff : business.getStaff()) {
                addIfNotNull(used, staff.getAvatarUrl());
                if (staff.getPortfolioImages() != null) {
                    for (String url : staff.getPortfolioImages()) {
                        addIfNotNull(used, url);
                    }
                }
            }
        }

        Long businessId = business.getId();
        for (String url : candidates) {
            if (url != null && !used.contains(url)) {
                afterCommit(() -> files.deleteOwnedByUrl(businessId, url));
            }
        }
    }

    private static void addIfNotNull(Set<String> set, String value) {
        if (value != null) {
            set.add(value);
        }
    }

    private static void afterCommit(Runnable task) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    task.run();
                }
            });
        } else {
            task.run();
        }
    }
}
