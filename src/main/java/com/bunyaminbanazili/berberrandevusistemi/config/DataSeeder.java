package com.bunyaminbanazili.berberrandevusistemi.config;

import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.SaloonService;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.enums.StaffRole;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.SaloonServiceRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.StaffRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.*;

/**
 * Geliştirme için örnek işletme (app.seed-demo=true ve veritabanı boşsa):
 * PWA: {publicBaseUrl}/b/usta-berber
 * Sahip: owner@demo.com / 123456  —  Çalışan: mehmet@demo.com / 123456
 */
@Component
public class DataSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    private final AppProperties props;
    private final BusinessRepository businessRepository;
    private final StaffRepository staffRepository;
    private final SaloonServiceRepository serviceRepository;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    public DataSeeder(AppProperties props, BusinessRepository businessRepository, StaffRepository staffRepository,
                      SaloonServiceRepository serviceRepository, PasswordEncoder passwordEncoder, Clock clock) {
        this.props = props;
        this.businessRepository = businessRepository;
        this.staffRepository = staffRepository;
        this.serviceRepository = serviceRepository;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (!props.seedDemo() || businessRepository.count() > 0) return;

        Business b = new Business();
        b.setName("Usta Berber");
        b.setSlug("usta-berber");
        b.setPhoneNumber("0216 123 45 67");
        b.setAddress("Atatürk Cad. No:42, Kadıköy / İstanbul");
        b.setBio("12 yıllık tecrübe, hijyen ve kaliteye önem veren modern erkek bakım salonu.");
        b.setAvatarUrl("https://images.unsplash.com/photo-1585747860715-2ba37e788b70?w=400");
        b.setCoverColor("#1F2937");
        b.setInstagramUrl("https://instagram.com/ustaberber");
        b.setLatitude(40.9909);
        b.setLongitude(29.0273);
        b.setGalleryImages(new ArrayList<>(List.of(
                "https://images.unsplash.com/photo-1503951914875-452162b0f3f1?w=800",
                "https://images.unsplash.com/photo-1605497788044-5a32c7078486?w=800")));
        b.setWorkStartTime(LocalTime.of(9, 0));
        b.setWorkEndTime(LocalTime.of(20, 0));
        b.setClosedDays(new HashSet<>(Set.of(7)));
        b.setSubscriptionEndsAt(LocalDate.now(clock).plusYears(1));
        b.setTrial(false);
        b.setPublished(true);
        businessRepository.save(b);

        List<SaloonService> services = new ArrayList<>();
        int order = 0;
        services.add(service(b, "Saç Kesimi", "Yıkama ve şekillendirme dahil", "300", 30, order++));
        services.add(service(b, "Sakal Tıraşı", "Sıcak havlu ile", "150", 15, order++));
        services.add(service(b, "Saç + Sakal", "Komple bakım", "400", 45, order++));
        services.add(service(b, "Saç Boyama", null, "800", 60, order++));
        services.add(service(b, "Cilt Bakımı", "Maske ve buhar", "350", 30, order));
        serviceRepository.saveAll(services);

        Staff owner = staff(b, "Ahmet Usta", "owner@demo.com", StaffRole.OWNER, "Usta Berber", 0);
        owner.setExperienceYears(12);
        owner.setCertificates(new ArrayList<>(List.of("Uluslararası Berberlik Sertifikası")));
        owner.setServices(new HashSet<>(services));

        Staff mehmet = staff(b, "Mehmet Kaya", "mehmet@demo.com", StaffRole.STAFF, "Berber", 1);
        mehmet.setExperienceYears(5);
        // Mehmet boya yapmıyor
        mehmet.setServices(new HashSet<>(services.subList(0, 3)));
        mehmet.getServices().add(services.get(4));
        mehmet.setOffDays(new HashSet<>(Set.of(1)));
        staffRepository.saveAll(List.of(owner, mehmet));

        log.info("Örnek işletme oluşturuldu: {}/b/usta-berber (owner@demo.com / 123456)", props.publicBaseUrl());
    }

    private SaloonService service(Business b, String name, String desc, String price, int minutes, int order) {
        SaloonService s = new SaloonService();
        s.setBusiness(b);
        s.setName(name);
        s.setDescription(desc);
        s.setPrice(new BigDecimal(price));
        s.setDurationMinutes(minutes);
        s.setSortOrder(order);
        return s;
    }

    private Staff staff(Business b, String name, String email, StaffRole role, String title, int order) {
        Staff s = new Staff();
        s.setBusiness(b);
        s.setFullName(name);
        s.setEmail(email);
        s.setPassword(passwordEncoder.encode("123456"));
        s.setRole(role);
        s.setTitle(title);
        s.setSortOrder(order);
        s.setEmailVerifiedAt(java.time.LocalDateTime.now(clock));
        return s;
    }
}
