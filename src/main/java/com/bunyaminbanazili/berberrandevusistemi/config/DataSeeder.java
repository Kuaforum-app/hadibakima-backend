package com.bunyaminbanazili.berberrandevusistemi.config;

import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.MediaTag;
import com.bunyaminbanazili.berberrandevusistemi.entity.SaloonService;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentSource;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus;
import com.bunyaminbanazili.berberrandevusistemi.enums.StaffRole;
import com.bunyaminbanazili.berberrandevusistemi.repository.MediaTagRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.AppointmentRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.SaloonServiceRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.StaffRepository;
import com.bunyaminbanazili.berberrandevusistemi.util.PhoneUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.*;

/**
 * Geliştirme için örnek işletme (app.seed-demo=true ve veritabanı boşsa):
 * PWA: {publicBaseUrl}/b/usta-berber
 * Sahip: owner@demo.com / 123456  —  Çalışan: mehmet@demo.com / 123456
 * Yalnız 'dev' profilinde ayrıca geçmiş/bugün/gelecek randevularla doldurulur (tanıtım ekranları dolu görünsün).
 * Testlerde (seed-demo=true ama dev profili yok) randevu üretilmez; testler kendi verisini kurar.
 */
@Component
public class DataSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    private final AppProperties props;
    private final BusinessRepository businessRepository;
    private final StaffRepository staffRepository;
    private final SaloonServiceRepository serviceRepository;
    private final AppointmentRepository appointmentRepository;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;
    private final Environment env;
    private final MediaTagRepository mediaTagRepository;

    public DataSeeder(AppProperties props, BusinessRepository businessRepository, StaffRepository staffRepository,
                      SaloonServiceRepository serviceRepository, AppointmentRepository appointmentRepository,
                      PasswordEncoder passwordEncoder, Clock clock, Environment env,
                      MediaTagRepository mediaTagRepository) {
        this.props = props;
        this.businessRepository = businessRepository;
        this.staffRepository = staffRepository;
        this.serviceRepository = serviceRepository;
        this.appointmentRepository = appointmentRepository;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
        this.env = env;
        this.mediaTagRepository = mediaTagRepository;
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
        b.setCategory(com.bunyaminbanazili.berberrandevusistemi.enums.BusinessCategory.KUAFOR);
        b.setAudience(com.bunyaminbanazili.berberrandevusistemi.enums.BusinessAudience.ERKEK);
        b.setGalleryImages(new ArrayList<>(List.of(
                "https://images.unsplash.com/photo-1503951914875-452162b0f3f1?w=800",
                "https://images.unsplash.com/photo-1605497788044-5a32c7078486?w=800",
                "https://images.unsplash.com/photo-1621605815971-fbc98d665033?w=800",
                "https://images.unsplash.com/photo-1599351431202-1e0f0137899a?w=800")));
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
        owner.setPortfolioImages(new ArrayList<>(List.of(
                "https://images.unsplash.com/photo-1622286342621-4bd786c2447c?w=800",
                "https://images.unsplash.com/photo-1567894340315-735d7c361db0?w=800")));
        mehmet.setPortfolioImages(new ArrayList<>(List.of(
                "https://images.unsplash.com/photo-1593702275687-f8b402bf1fb5?w=800")));
        staffRepository.saveAll(List.of(owner, mehmet));

        // Örnek medya etiketleri (hizmet + başlık); son galeri fotoğrafı bilerek etiketsiz
        LocalDateTime now = LocalDateTime.now(clock);
        List<String> g = b.getGalleryImages();
        mediaTagRepository.saveAll(List.of(
                new MediaTag(b.getId(), g.get(0), services.get(0).getId(), "Skin Fade", now),
                new MediaTag(b.getId(), g.get(1), services.get(1).getId(), "Sıcak havlu ile sakal tıraşı", now),
                new MediaTag(b.getId(), g.get(2), services.get(2).getId(), null, now),
                new MediaTag(b.getId(), owner.getPortfolioImages().get(0), services.get(3).getId(), "Balayage", now),
                new MediaTag(b.getId(), owner.getPortfolioImages().get(1), null, "Düğün öncesi bakım", now),
                new MediaTag(b.getId(), mehmet.getPortfolioImages().get(0), services.get(2).getId(), "Skin Fade & Sakal Çizimi", now)));

        if (env.acceptsProfiles(Profiles.of("dev")) && appointmentRepository.count() == 0) {
            int n = new DemoAppointments(b, owner, mehmet).seed();
            log.info("Örnek işletmeye {} randevu eklendi", n);
        }

        log.info("Örnek işletme oluşturuldu: {}/b/usta-berber (owner@demo.com / 123456)", props.publicBaseUrl());
    }

    /**
     * Tanıtım randevuları. Sabit tohumlu Random: her kurulumda aynı dağılım.
     * Kurallar: kapalı gün ve çalışanın izin günü atlanır; randevu kapanış saatini aşmaz;
     * aynı çalışanın randevuları çakışmaz (yarı açık [başlangıç, bitiş) aralıklarıyla denetlenir).
     */
    private final class DemoAppointments {
        private static final String[] NAMES = {
                "Ali Yılmaz", "Zeynep Kaya", "Murat Demir", "Elif Şahin", "Can Özkan", "Ayşe Çelik",
                "Emre Arslan", "Seda Yıldız", "Burak Kılıç", "Deniz Aydın", "Merve Koç", "Kaan Polat",
                "İrem Öztürk", "Onur Yavuz", "Ceren Güneş", "Tolga Erdem", "Selin Çetin", "Arda Özdemir"};

        private final Business b;
        private final Staff owner;
        private final Staff mehmet;
        private final Random rnd = new Random(42);
        private final Map<Staff, List<LocalDateTime[]>> busy = new HashMap<>();
        private final List<Appointment> out = new ArrayList<>();
        private final LocalDate today = LocalDate.now(clock);
        private final LocalDateTime now = LocalDateTime.now(clock);

        DemoAppointments(Business b, Staff owner, Staff mehmet) {
            this.b = b;
            this.owner = owner;
            this.mehmet = mehmet;
            busy.put(owner, new ArrayList<>());
            busy.put(mehmet, new ArrayList<>());
        }

        int seed() {
            // Son 7 gün: 5-8 tamamlanmış, aralarında 1-2 gelmedi
            for (int d = 7; d >= 1; d--) {
                LocalDate day = today.minusDays(d);
                int noShow = 1 + rnd.nextInt(2);
                fill(day, 5 + rnd.nextInt(4), AppointmentStatus.NO_SHOW, noShow, t -> true);
            }
            // Bugün: bitmiş saatler tamamlandı (en uzun randevu 105 dk), kalanlar onaylı
            fill(today, 3 + rnd.nextInt(2), AppointmentStatus.COMPLETED, 0, t -> !today.atTime(t).plusMinutes(105).isAfter(now));
            fill(today, 4 + rnd.nextInt(2), AppointmentStatus.CONFIRMED, 0, t -> today.atTime(t).isAfter(now));
            // Önümüzdeki 3 gün: 3-5 onaylı
            for (int d = 1; d <= 3; d++) {
                fill(today.plusDays(d), 3 + rnd.nextInt(3), AppointmentStatus.CONFIRMED, 0, t -> true);
            }
            // 3 bekleyen istek: bugün 1, sonraki açık gün 2 (biri "fark etmez": sahibe düşer, berber atanmamış)
            if (!isClosed(today)) pending(today, true);
            LocalDate next = nextOpenDay(today.plusDays(1));
            pending(next, true);
            pending(next, false);

            appointmentRepository.saveAll(out);
            return out.size();
        }

        /**
         * Gün için {@code count} randevu üretir. Geçmiş günlerde ilk {@code specialCount} tanesi
         * {@code status} (NO_SHOW), kalanı COMPLETED; bugün ve sonrası için hepsi {@code status}.
         */
        private int fill(LocalDate day, int count, AppointmentStatus status, int specialCount,
                         java.util.function.Predicate<LocalTime> slotOk) {
            if (isClosed(day)) return 0;
            List<LocalTime> slots = slots();
            Collections.shuffle(slots, rnd);
            int made = 0;
            for (LocalTime t : slots) {
                if (made >= count) break;
                if (!slotOk.test(t)) continue;
                Staff first = rnd.nextDouble() < 0.6 ? owner : mehmet;   // Ahmet Usta biraz daha dolu
                Staff second = first == owner ? mehmet : owner;
                for (Staff s : List.of(first, second)) {
                    List<SaloonService> svc = pickServices(s);
                    int minutes = svc.stream().mapToInt(SaloonService::getDurationMinutes).sum();
                    LocalDateTime start = day.atTime(t);
                    LocalDateTime end = start.plusMinutes(minutes);
                    if (!canWork(s, day) || end.toLocalTime().isAfter(b.getWorkEndTime())
                            || !end.toLocalDate().equals(day) || overlaps(s, start, end)) continue;
                    AppointmentStatus st = day.isBefore(today)
                            ? (made < specialCount ? status : AppointmentStatus.COMPLETED)
                            : status;
                    AppointmentSource src = st == AppointmentStatus.CONFIRMED && rnd.nextBoolean()
                            ? AppointmentSource.ONLINE : AppointmentSource.MANUAL;
                    add(s, start, minutes, svc, st, src, true);
                    busy.get(s).add(new LocalDateTime[]{start, end});
                    made++;
                    break;
                }
            }
            return made;
        }

        /** Bekleyen istek 1 saatlik sabit aralık; saati kapatmaz (iş kuralı), o yüzden busy'e eklenmez. */
        private void pending(LocalDate day, boolean assigned) {
            // "Fark etmez" istekleri de sahibe düşer (AppointmentService.createPublic ile aynı)
            List<LocalTime> free = new ArrayList<>();
            for (LocalTime t : slots()) {
                LocalDateTime start = day.atTime(t);
                if (start.isAfter(now) && !overlaps(owner, start, start.plusMinutes(30))) free.add(t);
            }
            if (free.isEmpty()) return;
            LocalDateTime start = day.atTime(free.get(rnd.nextInt(free.size())));
            add(owner, start, 30, pickServices(owner).subList(0, 1), AppointmentStatus.PENDING,
                    AppointmentSource.ONLINE, assigned);
        }

        private void add(Staff s, LocalDateTime start, int minutes, List<SaloonService> svc,
                         AppointmentStatus status, AppointmentSource source, boolean staffAssigned) {
            Appointment a = new Appointment();
            a.setBusiness(b);
            a.setStaff(s);
            a.setStaffAssigned(staffAssigned);
            a.setServices(new ArrayList<>(svc));
            a.setStartTime(start);
            a.setEndTime(start.plusMinutes(minutes));
            a.setDurationMinutes(minutes);
            a.setTotalPrice(svc.stream().map(SaloonService::getPrice).reduce(BigDecimal.ZERO, BigDecimal::add));
            a.setStatus(status);
            a.setSource(source);
            a.setCustomerName(NAMES[out.size() % NAMES.length]);
            // Tanıtım görüntülerinde gerçek numaraya denk gelmesin: 0555 000 00 XX
            a.setCustomerPhone(PhoneUtil.normalize(String.format("055500000%02d", out.size() + 1)));
            a.setManageToken(UUID.randomUUID().toString().replace("-", ""));
            out.add(a);
        }

        /** Çalışanın verebildiği hizmetlerden 1 ya da (%30) 2 tane. */
        private List<SaloonService> pickServices(Staff s) {
            List<SaloonService> own = new ArrayList<>(s.getServices());
            own.sort(Comparator.comparing(SaloonService::getSortOrder));
            Collections.shuffle(own, rnd);
            return own.subList(0, rnd.nextDouble() < 0.3 && own.size() > 1 ? 2 : 1);
        }

        private boolean overlaps(Staff s, LocalDateTime start, LocalDateTime end) {
            for (LocalDateTime[] r : busy.get(s)) {
                if (start.isBefore(r[1]) && r[0].isBefore(end)) return true;
            }
            return false;
        }

        private boolean canWork(Staff s, LocalDate day) {
            return !s.getOffDays().contains(day.getDayOfWeek().getValue());
        }

        private boolean isClosed(LocalDate day) {
            return b.getClosedDays().contains(day.getDayOfWeek().getValue());
        }

        private LocalDate nextOpenDay(LocalDate from) {
            LocalDate d = from;
            while (isClosed(d)) d = d.plusDays(1);
            return d;
        }

        private List<LocalTime> slots() {
            List<LocalTime> list = new ArrayList<>();
            for (LocalTime t = b.getWorkStartTime(); t.isBefore(b.getWorkEndTime()); t = t.plusMinutes(30)) {
                list.add(t);
            }
            return list;
        }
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
