package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.enums.StaffRole;
import com.bunyaminbanazili.berberrandevusistemi.enums.SubscriptionPlan;
import com.bunyaminbanazili.berberrandevusistemi.exception.ResourceAlreadyExistsException;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.StaffRepository;
import com.bunyaminbanazili.berberrandevusistemi.util.StaffTitles;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;

/** Yeni işletme + sahip hesabı açar. Hem mobil uygulamadan kayıt hem yönetici paneli bunu kullanır. */
@Service
public class OnboardingService {

    private final BusinessRepository businessRepository;
    private final StaffRepository staffRepository;
    private final StaffService staffService;
    private final BusinessService businessService;

    public OnboardingService(BusinessRepository businessRepository, StaffRepository staffRepository,
                             StaffService staffService, BusinessService businessService) {
        this.businessRepository = businessRepository;
        this.staffRepository = staffRepository;
        this.staffService = staffService;
        this.businessService = businessService;
    }

    /**
     * @param slug boşsa işletme adından benzersiz üretilir
     * @param subscriptionEndsAt abonelik/deneme bitiş günü
     * @param trial kendi kaydolan işletmeler için true
     */
    @Transactional
    public Business createBusiness(String businessName, String slug, String ownerFullName, String ownerEmail,
                                   String ownerPassword, String ownerPhone, LocalDate subscriptionEndsAt, boolean trial) {
        String finalSlug;
        if (slug != null && !slug.isBlank()) {
            if (businessRepository.existsBySlug(slug)) {
                throw new ResourceAlreadyExistsException("Bu kısa ad zaten kullanılıyor");
            }
            finalSlug = slug;
        } else {
            finalSlug = businessService.uniqueSlug(businessName);
        }

        Business b = new Business();
        b.setName(businessName.trim());
        b.setSlug(finalSlug);
        b.setPhoneNumber(ownerPhone == null || ownerPhone.isBlank() ? null : ownerPhone.trim());
        // Varsayılan: Pazar kapalı, 09:00-19:00 (işletme profilinden değiştirir)
        b.setClosedDays(new HashSet<>(Set.of(7)));
        b.setSubscriptionEndsAt(subscriptionEndsAt);
        b.setTrial(trial);
        b.setPlan(trial ? SubscriptionPlan.PRO : SubscriptionPlan.PREMIUM);
        // Yöneticinin açtığı işletme direkt yayında; uygulamadan kaydolan, sahibi e-postasını doğrulayınca yayına girer
        b.setPublished(!trial);
        businessRepository.save(b);

        // E-posta kontrolü burada; kullanılıyorsa istisna tüm işlemi geri alır (işletme de kaydedilmez)
        Staff owner = staffService.newStaff(b, ownerFullName, ownerEmail, ownerPassword, ownerPhone, StaffRole.OWNER);
        owner.setTitle(StaffTitles.OWNER_TITLE);
        if (!trial) owner.setEmailVerifiedAt(java.time.LocalDateTime.now());
        staffRepository.save(owner);
        b.getStaff().add(owner);
        return b;
    }
}
