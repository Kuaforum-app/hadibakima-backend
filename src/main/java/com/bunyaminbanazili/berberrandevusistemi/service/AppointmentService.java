package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.SaloonService;
import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentSource;
import com.bunyaminbanazili.berberrandevusistemi.enums.AppointmentStatus;
import com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException;
import com.bunyaminbanazili.berberrandevusistemi.exception.ConflictException;
import com.bunyaminbanazili.berberrandevusistemi.exception.ForbiddenException;
import com.bunyaminbanazili.berberrandevusistemi.exception.ResourceNotFoundException;
import com.bunyaminbanazili.berberrandevusistemi.mapper.DtoMapper;
import com.bunyaminbanazili.berberrandevusistemi.notification.NotificationService;
import com.bunyaminbanazili.berberrandevusistemi.repository.AppointmentRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.SaloonServiceRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.StaffRepository;
import com.bunyaminbanazili.berberrandevusistemi.request.ApproveAppointmentRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.ManualAppointmentRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.PublicBookingRequest;
import com.bunyaminbanazili.berberrandevusistemi.request.RescheduleRequest;
import com.bunyaminbanazili.berberrandevusistemi.response.*;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import com.bunyaminbanazili.berberrandevusistemi.util.PhoneUtil;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class AppointmentService {

    /** Elle randevuda ad yazılmadıysa kullanılan ad (kapıdan gelen müşteri için hızlı kayıt). */
    static final String MANUAL_DEFAULT_NAME = "Müşteri";

    /**
     * Online istek, seçilen hizmetlerin toplam süresi kadar yer tutar ({@link #requestMinutes}); müşteri
     * yalnız bu sürenin sığdığı saatleri görür (22 Kasım, M8 güncellendi). Hiçbir hizmette süre girilmemişse
     * bu varsayılan kullanılır. Saat ızgarasının adımı bu değil, {@code app.slot-minutes} (30 dk).
     */
    public static final int DEFAULT_REQUEST_MINUTES = 60;

    /** Bir randevunun en az süresi. Panelde manuel ekleme ve onaylama bu tabanı kullanır. */
    public static final int MIN_DURATION_MINUTES = 30;

    private final AppointmentRepository appointmentRepository;
    private final BusinessRepository businessRepository;
    private final StaffRepository staffRepository;
    private final SaloonServiceRepository serviceRepository;
    private final AvailabilityService availability;
    private final PanelAccess access;
    private final DtoMapper mapper;
    private final AppProperties props;
    private final Clock clock;
    private final NotificationService notifications;
    private final BookingFloodGuard floodGuard;

    public AppointmentService(AppointmentRepository appointmentRepository,
                              BusinessRepository businessRepository,
                              StaffRepository staffRepository,
                              SaloonServiceRepository serviceRepository,
                              AvailabilityService availability,
                              PanelAccess access,
                              DtoMapper mapper,
                              AppProperties props,
                              Clock clock,
                              NotificationService notifications,
                              BookingFloodGuard floodGuard) {
        this.floodGuard = floodGuard;
        this.appointmentRepository = appointmentRepository;
        this.businessRepository = businessRepository;
        this.staffRepository = staffRepository;
        this.serviceRepository = serviceRepository;
        this.availability = availability;
        this.access = access;
        this.mapper = mapper;
        this.props = props;
        this.clock = clock;
        this.notifications = notifications;
    }

    // =====================================================================
    //  MÜŞTERİ (PWA) TARAFI
    // =====================================================================

    @Transactional(readOnly = true)
    public PublicBusinessResponse getPublicBusiness(String slug) {
        Business b = findPublishedBusiness(slug);
        if (!b.isActive()) throw new ResourceNotFoundException("İşletme bulunamadı");
        List<SaloonService> services = serviceRepository.findByBusinessIdAndActiveTrueOrderBySortOrderAscIdAsc(b.getId());
        List<Staff> staff = staffRepository.findByBusinessIdAndActiveTrueOrderBySortOrderAscIdAsc(b.getId());
        return mapper.toPublicBusiness(b, services, staff);
    }

    /** Seçilen hizmetler için o günün müsait saatleri. staffId boşsa tüm uygun berberlerin birleşimi. */
    @Transactional(readOnly = true)
    public List<SlotResponse> getPublicSlots(String slug, Long staffId, List<Long> serviceIds, LocalDate date) {
        Business b = findPublishedBusiness(slug);
        if (!b.isOpenForBooking(today()) || !withinBookingWindow(date)) return List.of();
        List<SaloonService> services = resolveServices(b, serviceIds);
        return mergeSlots(eligibleStaff(b, staffId, services), date, requestMinutes(services));
    }

    /** Önümüzdeki günlerden hangilerinde boş yer var (takvimde gri/aktif göstermek için). */
    @Transactional(readOnly = true)
    public List<DayAvailabilityResponse> getPublicDays(String slug, Long staffId, List<Long> serviceIds,
                                                       LocalDate from, int days) {
        Business b = findPublishedBusiness(slug);
        LocalDate start = from != null && from.isAfter(today()) ? from : today();
        int count = Math.min(Math.max(days, 1), 31);
        boolean open = b.isOpenForBooking(today());
        List<SaloonService> services = resolveServices(b, serviceIds);
        List<Staff> staff = eligibleStaff(b, staffId, services);
        int minutes = requestMinutes(services);

        // Çalışan başına aralık için tek sorgu (gün başına sorgu yerine; G-047)
        Map<LocalDate, Integer> counts = open
                ? availability.freeSlotCountsByDay(staff, start, count, minutes)
                : Map.of();
        List<DayAvailabilityResponse> result = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            LocalDate d = start.plusDays(i);
            boolean bookable = open && withinBookingWindow(d);
            int free = bookable ? counts.getOrDefault(d, 0) : 0;
            result.add(new DayAvailabilityResponse(d, free > 0, free, dayReason(staff, d, free, bookable, minutes)));
        }
        return result;
    }

    @Transactional
    public PublicAppointmentResponse createPublic(String slug, PublicBookingRequest req, String clientKey) {
        Business b = findPublishedBusiness(slug);
        if (!b.isOpenForBooking(today())) {
            throw new ForbiddenException("Bu işletme şu an online randevu kabul etmiyor");
        }
        String phone = PhoneUtil.normalize(req.customerPhone());
        LocalDateTime start = req.startTime().truncatedTo(ChronoUnit.MINUTES);
        if (!withinBookingWindow(start.toLocalDate())) {
            throw new BadRequestException("En fazla " + props.bookingWindowDays() + " gün sonrasına randevu alabilirsiniz");
        }
        long active = appointmentRepository.countActiveByPhone(b.getId(), phone, LocalDateTime.now(clock),
                List.of(AppointmentStatus.PENDING, AppointmentStatus.CONFIRMED));
        if (active >= props.maxActiveBookingsPerPhone()) {
            throw new ConflictException("Bu numarayla zaten " + active + " aktif randevunuz var");
        }
        List<SaloonService> services = resolveServices(b, req.serviceIds());
        int minutes = requestMinutes(services);
        LocalDateTime end = start.plusMinutes(minutes);

        // Saat, berberin çalışma saatinde ve onaylı bir randevuyla çakışmayan, hizmetlerin toplam süresi kadar bir aralık olmalı.
        // "Fark etmez" seçildiyse o saatte en az bir uygun berberin boş olması yeterli; berberi sahip atar.
        Staff chosen = eligibleStaff(b, req.staffId(), services).stream()
                .filter(s -> availability.freeSlots(s, start.toLocalDate(), minutes, null).contains(start.toLocalTime()))
                .min(Comparator.comparingInt(s -> appointmentRepository
                        .findOverlapping(s.getId(), start, end, List.of(AppointmentStatus.PENDING)).size()))
                .orElseThrow(() -> ConflictException.slotTaken("Seçilen saat artık müsait değil, lütfen başka bir saat seçin"));

        boolean anyStaff = req.staffId() == null;
        // "Fark etmez": istek işletme sahibine düşer, onaylarken berberi o seçer (çalışanlar bu isteği görmez)
        Staff holder = anyStaff ? ownerOf(b).orElse(chosen) : chosen;
        // Saatlik istek üst sınırı (işletme + aynı adres): bildirim seli olmasın. Geçersiz istek hakkı tüketmesin diye en sonda
        floodGuard.check(b.getId(), clientKey);
        Appointment a = newAppointment(b, holder, services, start, minutes, totalPrice(services));
        a.setStaffAssigned(!anyStaff);
        a.setCustomerName(req.customerName().trim());
        a.setCustomerPhone(phone);
        a.setNote(blankToNull(req.note()));
        a.setSource(AppointmentSource.ONLINE);
        // İstek: berber süreyi belirleyip onaylayana kadar bekler
        a.setStatus(AppointmentStatus.PENDING);
        Appointment saved = appointmentRepository.save(a);
        notifications.newRequest(saved);
        return mapper.toPublicAppointment(saved, isCancellable(saved));
    }

    @Transactional(readOnly = true)
    public PublicAppointmentResponse getByToken(String token) {
        Appointment a = findByToken(token);
        return mapper.toPublicAppointment(a, isCancellable(a));
    }

    @Transactional
    public PublicAppointmentResponse cancelByToken(String token) {
        // Kilitli okuma: eşzamanlı iki iptal isteğinden yalnız biri geçer, diğeri "zaten iptal" görür
        Appointment a = appointmentRepository.findByManageTokenForUpdate(token)
                .orElseThrow(() -> new ResourceNotFoundException("Randevu bulunamadı"));
        if (!a.getStatus().isActive()) {
            throw new BadRequestException("Bu randevu zaten iptal edilmiş veya tamamlanmış");
        }
        if (!isCancellable(a)) {
            throw new BadRequestException("Randevuya " + props.cancelMinHours()
                    + " saatten az kaldığı için online iptal edilemez, lütfen işletmeyi arayın");
        }
        a.clearProposal();
        a.setStatus(AppointmentStatus.CANCELED);
        notifications.canceledByCustomer(a);
        return mapper.toPublicAppointment(a, false);
    }

    // =====================================================================
    //  PANEL (BERBER / SAHİP) TARAFI
    // =====================================================================

    @Transactional(readOnly = true)
    public List<AppointmentResponse> listForPanel(CustomUserDetails user, Long staffId, LocalDate from, LocalDate to) {
        LocalDate f = from != null ? from : today();
        LocalDate t = to != null ? to : f;
        if (t.isBefore(f)) throw new BadRequestException("Bitiş tarihi başlangıçtan önce olamaz");
        if (ChronoUnit.DAYS.between(f, t) > 62) throw new BadRequestException("En fazla 62 günlük aralık listelenebilir");
        Long filter = access.listFilterStaffId(user, staffId);
        return appointmentRepository.findForPanel(user.getBusinessId(), filter, f.atStartOfDay(), t.plusDays(1).atStartOfDay())
                .stream().map(mapper::toAppointment).toList();
    }

    @Transactional
    public AppointmentResponse createManual(CustomUserDetails user, ManualAppointmentRequest req) {
        Staff target = access.targetStaff(user, req.staffId());
        Business b = target.getBusiness();
        access.requireActiveSubscription(b);

        List<SaloonService> services = resolveServices(b, req.serviceIds());
        int duration = req.durationMinutes();
        BigDecimal price = req.totalPrice() != null ? req.totalPrice() : totalPrice(services);
        LocalDateTime start = req.startTime().truncatedTo(ChronoUnit.MINUTES);
        LocalDateTime end = start.plusMinutes(duration);

        Staff staff = staffRepository.findByIdForUpdate(target.getId()).orElseThrow();
        // Elle kayıt mesai dışında da yapılabilir (dükkâna gelmiş müşterinin deftere işlenmesi).
        // Pencere kontrolü yalnız onay ve taşıma yollarında (approve/reschedule) uygulanır.
        if (!availability.isFreeIgnoringWorkingWindow(staff, start, end, null)) {
            throw ConflictException.slotTaken("Bu saatte başka bir randevu veya kapalı saat var");
        }
        Appointment a = newAppointment(b, staff, services, start, duration, price);
        // Hızlı kayıt: ad yazılmadıysa genel ad (kolon NOT NULL)
        String name = req.customerName() == null ? "" : req.customerName().trim();
        a.setCustomerName(name.isEmpty() ? MANUAL_DEFAULT_NAME : name);
        a.setCustomerPhone(PhoneUtil.normalizeOptional(req.customerPhone()));
        a.setNote(blankToNull(req.note()));
        a.setSource(AppointmentSource.MANUAL);
        // Geçmişe kayıt (dükkana gelip gitmiş müşteri) direkt tamamlandı sayılır
        a.setStatus(end.isAfter(LocalDateTime.now(clock)) ? AppointmentStatus.CONFIRMED : AppointmentStatus.COMPLETED);
        Appointment saved = appointmentRepository.save(a);
        notifications.changed(saved);
        return mapper.toAppointment(saved);
    }

    @Transactional
    public AppointmentResponse updateStatus(CustomUserDetails user, Long id, AppointmentStatus status) {
        Appointment a = findForPanel(user, id);
        if (!a.getStatus().canMoveTo(status)) {
            throw new BadRequestException(a.getStatus() + " durumundaki randevu " + status + " yapılamaz");
        }
        // M6: Gelecekteki randevu COMPLETED/NO_SHOW yapılamaz
        if ((status == AppointmentStatus.COMPLETED || status == AppointmentStatus.NO_SHOW)
                && a.getStartTime().isAfter(LocalDateTime.now(clock))) {
            throw new BadRequestException("Randevu saati gelmeden tamamlandı ya da gelmedi olarak işaretlenemez");
        }
        if (status == AppointmentStatus.CONFIRMED) {
            // CONFIRMED'a çevirmek takvimde yeni bir randevu taahhüdü doğurur: abonelik aktif olmalı.
            // İptal / COMPLETED / NO_SHOW serbesttir; işletme aboneliği bitse de randevularını kapatabilir.
            access.requireActiveSubscription(a.getStaff().getBusiness());
            /*
             * "Yanlış işaretledim, geri alayım" (COMPLETED/NO_SHOW → CONFIRMED): bu saat arada
             * başkasına verilmiş olabilir. Kontrol yapılmadan geri alınırsa aynı saate İKİ onaylı
             * randevu yazılır ve berber iki müşteriyi aynı saate çağırır.
             *
             * SIRA ÖNEMLİ: önce satır kilidi (findByIdForUpdate), sonra çakışma kontrolü.
             * Ters sırada iki eşzamanlı istek birbirini görmeden geçer.
             */
            Staff staff = staffRepository.findByIdForUpdate(a.getStaff().getId()).orElseThrow();
            if (!availability.isFree(staff, a.getStartTime(), a.getEndTime(), a.getId())) {
                throw ConflictException.slotTaken(
                        "Bu saat artık dolu (başka randevu, izin veya kapalı saat); randevu onaylı duruma alınamaz");
            }
        }
        a.clearProposal();
        a.setStatus(status);
        notifications.changed(a);
        return mapper.toAppointment(a);
    }

    /** Bekleyen isteği onayla: berber süreyi (ve gerekirse saati / berberi / fiyatı) belirler. */
    @Transactional
    public AppointmentResponse approve(CustomUserDetails user, Long id, ApproveAppointmentRequest req) {
        Appointment a = findForPanel(user, id);
        if (a.getStatus() != AppointmentStatus.PENDING) {
            throw new BadRequestException("Sadece onay bekleyen istekler onaylanabilir");
        }
        // Onay, takvimde yeni bir randevu taahhüdü doğurur: abonelik aktif olmalı.
        access.requireActiveSubscription(a.getStaff().getBusiness());
        if (!a.isStaffAssigned() && req.staffId() == null) {
            throw new BadRequestException("Müşteri personel seçmedi; onaylarken randevuyu hangi personelin alacağını seçin");
        }
        Staff target = access.targetStaff(user, req.staffId() != null ? req.staffId() : a.getStaff().getId());
        for (SaloonService s : a.getServices()) {
            if (!target.canPerform(s)) {
                throw new BadRequestException(target.getFullName() + " bu hizmeti vermiyor: " + s.getName());
            }
        }
        LocalDateTime start = (req.startTime() != null ? req.startTime() : a.getStartTime()).truncatedTo(ChronoUnit.MINUTES);
        LocalDateTime end = start.plusMinutes(req.durationMinutes());

        // Satır kilidi: aynı berberde iki isteğin aynı anda çakışacak şekilde onaylanmasını engeller
        Staff staff = staffRepository.findByIdForUpdate(target.getId()).orElseThrow();
        if (!availability.isFree(staff, start, end, a.getId())) {
            throw ConflictException.slotTaken("Bu saat aralığında onaylı başka bir randevu veya kapalı saat var");
        }
        a.clearProposal();
        Long previousStaffId = a.getStaff().getId();
        a.setStaff(staff);
        a.setStartTime(start);
        a.setEndTime(end);
        a.setDurationMinutes(req.durationMinutes());
        if (req.totalPrice() != null) a.setTotalPrice(req.totalPrice());
        a.setStaffAssigned(true);
        a.setStatus(AppointmentStatus.CONFIRMED);
        notifications.changed(a, previousStaffId);
        return mapper.toAppointment(a);
    }

    /** Bekleyen isteği reddet (müşteri randevu linkinde "uygun değil" + açıklamayı görür). */
    @Transactional
    public AppointmentResponse reject(CustomUserDetails user, Long id, String reason) {
        Appointment a = findForPanel(user, id);
        if (a.getStatus() != AppointmentStatus.PENDING) {
            throw new BadRequestException("Sadece onay bekleyen istekler reddedilebilir");
        }
        a.clearProposal();
        a.setStatus(AppointmentStatus.REJECTED);
        a.setRejectReason(blankToNull(reason));
        notifications.changed(a);
        return mapper.toAppointment(a);
    }

    @Transactional
    public AppointmentResponse reschedule(CustomUserDetails user, Long id, RescheduleRequest req) {
        Appointment a = findForPanel(user, id);
        // Müşteriden saat değişikliği yanıtı bekleniyor (PENDING + öneri): önce öneri geri çekilmeli
        if (a.hasProposal()) {
            throw ConflictException.slotTaken("Önce mevcut öneriyi iptal edin");
        }
        if (!a.getStatus().isActive()) {
            throw new BadRequestException("Sadece bekleyen veya onaylı randevular taşınabilir");
        }
        // Taşıma, takvimde yeni bir randevu taahhüdü doğurur: abonelik aktif olmalı.
        access.requireActiveSubscription(a.getStaff().getBusiness());
        if (!a.isStaffAssigned() && req.staffId() == null) {
            throw new BadRequestException("Müşteri personel seçmedi; taşırken randevuyu hangi personelin alacağını seçin");
        }
        Staff target = access.targetStaff(user, req.staffId() != null ? req.staffId() : a.getStaff().getId());
        for (SaloonService s : a.getServices()) {
            if (!target.canPerform(s)) {
                throw new BadRequestException(target.getFullName() + " bu hizmeti vermiyor: " + s.getName());
            }
        }
        LocalDateTime start = req.startTime().truncatedTo(ChronoUnit.MINUTES);
        LocalDateTime end = start.plusMinutes(a.getDurationMinutes());
        Staff staff = staffRepository.findByIdForUpdate(target.getId()).orElseThrow();
        if (!availability.isFree(staff, start, end, a.getId())) {
            throw ConflictException.slotTaken("Bu saatte başka bir randevu veya kapalı saat var");
        }

        // ONERI DALI: CONFIRMED ve telefon varsa öneri oluştur, doğrudan taşıma yapma
        if (a.getStatus() == AppointmentStatus.CONFIRMED && a.getCustomerPhone() != null) {
            // Önce mevcut öneri varsa hata ver (durum kontrolünden ÖNCE)
            if (a.hasProposal()) {
                throw ConflictException.slotTaken("Önce mevcut öneriyi iptal edin");
            }
            LocalDateTime now = LocalDateTime.now(clock);
            LocalDateTime expires = (start.isBefore(a.getStartTime()) ? start : a.getStartTime()).minusHours(1);
            if (!expires.isAfter(now)) {
                throw new BadRequestException("Bu randevu için öneri süresi kalmadı");
            }
            a.setProposedStartTime(start);
            a.setProposedEndTime(end);
            a.setProposedStaff(staff);
            a.setProposedAt(now);
            a.setProposalExpiresAt(expires);
            // startTime/endTime/staff DEĞİŞMEZ
            a.setStatus(AppointmentStatus.PENDING);
            notifications.changed(a);
            return mapper.toAppointment(a);
        }

        // Aksi halde (PENDING ya da telefon yok) doğrudan taşıma
        Long previousStaffId = a.getStaff().getId();
        a.setStaff(staff);
        a.setStartTime(start);
        a.setEndTime(end);
        if (req.staffId() != null) a.setStaffAssigned(true);
        notifications.changed(a, previousStaffId);
        return mapper.toAppointment(a);
    }

    /** Panelde manuel ekleme ekranı için önümüzdeki günlerden hangilerinde bu süreye boş yer var (kapalı/dolu günler soluk). */
    @Transactional(readOnly = true)
    public List<DayAvailabilityResponse> panelFreeDays(CustomUserDetails user, Long staffId, LocalDate from,
                                                       int days, int durationMinutes) {
        Staff staff = access.targetStaff(user, staffId);
        LocalDate start = from != null && from.isAfter(today()) ? from : today();
        int count = Math.min(Math.max(days, 1), 31);
        int minutes = Math.max(MIN_DURATION_MINUTES, durationMinutes);
        List<DayAvailabilityResponse> result = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            LocalDate d = start.plusDays(i);
            int free = availability.freeSlots(staff, d, minutes, null).size();
            result.add(new DayAvailabilityResponse(d, free > 0, free, dayReason(List.of(staff), d, free, true, minutes)));
        }
        return result;
    }

    /** Panelde manuel ekleme ekranı için o günün boş saatleri. */
    @Transactional(readOnly = true)
    public List<LocalTime> panelFreeSlots(CustomUserDetails user, Long staffId, LocalDate date, int durationMinutes) {
        Staff staff = access.targetStaff(user, staffId);
        return availability.freeSlots(staff, date != null ? date : today(), Math.max(MIN_DURATION_MINUTES, durationMinutes), null);
    }

    @Transactional(readOnly = true)
    public List<CustomerSummaryResponse> searchCustomers(CustomUserDetails user, String q) {
        String query = q == null || q.isBlank() ? null : q.trim();
        // Çalışan sadece kendi müşterilerini görür; sahip işletmenin tüm müşterilerini
        Long staffFilter = user.isOwner() ? null : user.getStaffId();
        return appointmentRepository.findCustomers(user.getBusinessId(), staffFilter, query, PageRequest.of(0, 20));
    }

    // =====================================================================
    //  YENİ METOTLAR: ÖNERİ YÖNETİMİ
    // =====================================================================

    @Transactional
    public AppointmentResponse cancelProposal(CustomUserDetails user, Long id) {
        Appointment a = findForPanel(user, id);
        if (!a.hasProposal()) {
            throw new BadRequestException("Bu randevu için bekleyen öneri yok");
        }
        a.clearProposal();
        // Eski saat boşsa CONFIRMED'a dön, değilse PENDING kal
        Staff staff = staffRepository.findByIdForUpdate(a.getStaff().getId()).orElseThrow();
        // Zaten verilmiş saat: mesai dışına elle yazılmış olabilir, yalnız çakışmaya bakılır
        if (availability.isFreeIgnoringWorkingWindow(staff, a.getStartTime(), a.getEndTime(), a.getId())) {
            a.setStatus(AppointmentStatus.CONFIRMED);
        } else {
            a.setStatus(AppointmentStatus.PENDING);
        }
        notifications.changed(a);
        return mapper.toAppointment(a);
    }

    @Transactional(noRollbackFor = {ConflictException.class, BadRequestException.class})
    public PublicAppointmentResponse acceptProposal(String token) {
        Appointment a = appointmentRepository.findByManageTokenForUpdate(token)
                .orElseThrow(() -> new ResourceNotFoundException("Randevu bulunamadı"));
        if (!a.hasProposal()) {
            throw new BadRequestException("Bu randevu için bekleyen öneri yok");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        if (a.getStatus() != AppointmentStatus.PENDING || a.getProposalExpiresAt() == null || !a.getProposalExpiresAt().isAfter(now)) {
            boolean wasHeld = a.getStatus() == AppointmentStatus.PENDING;
            a.clearProposal();
            // Süresi dolan istek: randevu iptal (RequestJobs.expireProposals ile aynı kural)
            if (wasHeld) {
                a.setStatus(AppointmentStatus.CANCELED);
                a.setRejectReason(com.bunyaminbanazili.berberrandevusistemi.notification.RequestJobs.PROPOSAL_EXPIRED_REASON);
                notifications.proposalExpired(a);
            }
            throw new BadRequestException("Önerinin süresi doldu");
        }
        // Önerilen personel ayrıldıysa öneri düşer; istek işletmenin İstekler listesine döner
        if (!a.getProposedStaff().isActive()) {
            a.clearProposal();
            notifications.changed(a);
            throw ConflictException.slotTaken("Bu saat artık uygun değil");
        }
        Staff staff = staffRepository.findByIdForUpdate(a.getProposedStaff().getId()).orElseThrow();
        if (!availability.isFree(staff, a.getProposedStartTime(), a.getProposedEndTime(), a.getId())) {
            a.clearProposal();
            notifications.changed(a);
            throw ConflictException.slotTaken("Bu saat artık uygun değil");
        }
        Long previousStaffId = a.getStaff().getId();
        a.setStaff(staff);
        a.setStartTime(a.getProposedStartTime());
        a.setEndTime(a.getProposedEndTime());
        a.setStaffAssigned(true);
        a.clearProposal();
        a.setStatus(AppointmentStatus.CONFIRMED);
        notifications.proposalAccepted(a, previousStaffId);
        return mapper.toPublicAppointment(a, isCancellable(a));
    }

    @Transactional(noRollbackFor = {ConflictException.class, BadRequestException.class})
    public PublicAppointmentResponse declineProposal(String token) {
        Appointment a = appointmentRepository.findByManageTokenForUpdate(token)
                .orElseThrow(() -> new ResourceNotFoundException("Randevu bulunamadı"));
        if (!a.hasProposal()) {
            throw new BadRequestException("Bu randevu için bekleyen öneri yok");
        }
        // Eski saat bilgilerini sakla
        Staff oldStaff = a.getStaff();
        LocalDateTime oldStart = a.getStartTime();
        LocalDateTime oldEnd = a.getEndTime();

        a.clearProposal();

        // Eski saatin müsaitliğini kilitli kontrol et
        Staff staff = staffRepository.findByIdForUpdate(oldStaff.getId()).orElseThrow();
        if (availability.isFreeIgnoringWorkingWindow(staff, oldStart, oldEnd, a.getId())) {
            a.setStatus(AppointmentStatus.CONFIRMED);
            notifications.proposalDeclined(a);
        } else {
            a.setStatus(AppointmentStatus.PENDING);
            notifications.changed(a);
            throw ConflictException.slotTaken("Eski saat artık dolu, lütfen yeni bir saat seçin");
        }
        return mapper.toPublicAppointment(a, isCancellable(a));
    }

    @Transactional(noRollbackFor = {ConflictException.class, BadRequestException.class})
    public PublicAppointmentResponse customerReschedule(String token, LocalDateTime startTime) {
        Appointment a = appointmentRepository.findByManageTokenForUpdate(token)
                .orElseThrow(() -> new ResourceNotFoundException("Randevu bulunamadı"));

        // Kosul: status PENDING ve hasProposal()
        if (a.getStatus() != AppointmentStatus.PENDING || !a.hasProposal()) {
            throw new BadRequestException("Bu randevu için saat değişikliği istenmedi");
        }
        if (a.getProposalExpiresAt() == null || !a.getProposalExpiresAt().isAfter(LocalDateTime.now(clock))) {
            a.clearProposal();
            a.setStatus(AppointmentStatus.CANCELED);
            a.setRejectReason(com.bunyaminbanazili.berberrandevusistemi.notification.RequestJobs.PROPOSAL_EXPIRED_REASON);
            notifications.proposalExpired(a);
            throw new BadRequestException("Önerinin süresi doldu");
        }

        LocalDateTime start = startTime.truncatedTo(ChronoUnit.MINUTES);
        if (!withinBookingWindow(start.toLocalDate())) {
            throw new BadRequestException("En fazla " + props.bookingWindowDays() + " gün sonrasına randevu alabilirsiniz");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        if (!start.isAfter(now)) {
            throw new BadRequestException("Geçmiş bir saat seçilemez");
        }

        int duration = a.getDurationMinutes();
        LocalDateTime end = start.plusMinutes(duration);

        // Berberi kilitle
        Staff staff = staffRepository.findByIdForUpdate(a.getStaff().getId()).orElseThrow();
        if (!availability.isFree(staff, start, end, a.getId())) {
            throw ConflictException.slotTaken("Seçilen saat artık müsait değil, lütfen başka bir saat seçin");
        }

        // Basarida: startTime/endTime yazilir, clearProposal(), status PENDING kalir
        a.setStartTime(start);
        a.setEndTime(end);
        a.clearProposal();
        // status PENDING kalir (isletme yeniden onaylar)
        notifications.newRequest(a);
        return mapper.toPublicAppointment(a, isCancellable(a));
    }

    // =====================================================================
    //  YARDIMCILAR
    // =====================================================================

    /** İşletme müşteriye (WhatsApp ile) hatırlattı; randevu satırında "hatırlatıldı" görünsün. */
    @Transactional
    public AppointmentResponse markCustomerReminded(CustomUserDetails user, Long id) {
        Appointment a = findForPanel(user, id);
        if (a.getStatus() != AppointmentStatus.CONFIRMED) {
            throw new BadRequestException("Sadece onaylı randevu için hatırlatma işaretlenebilir");
        }
        a.setCustomerRemindedAt(LocalDateTime.now(clock));
        return mapper.toAppointment(a);
    }

    private Appointment findForPanel(CustomUserDetails user, Long id) {
        Appointment a = appointmentRepository.findByIdAndBusinessIdForUpdate(id, user.getBusinessId())
                .orElseThrow(() -> new ResourceNotFoundException("Randevu bulunamadı"));
        if (!user.isOwner() && !a.getStaff().getId().equals(user.getStaffId())) {
            // Başka berberin randevusunun varlığını bile belli etme
            throw new ResourceNotFoundException("Randevu bulunamadı");
        }
        return a;
    }

    /** Randevu linki, randevu bitiminden bu kadar gün sonra açılmaz (eski WhatsApp/tarayıcı geçmişi). */
    public static final int MANAGE_LINK_DAYS_AFTER_END = 30;

    private Appointment findByToken(String token) {
        Appointment a = appointmentRepository.findByManageToken(token)
                .orElseThrow(() -> new ResourceNotFoundException("Randevu bulunamadı"));
        if (a.getEndTime().plusDays(MANAGE_LINK_DAYS_AFTER_END).isBefore(LocalDateTime.now(clock))) {
            throw new ResourceNotFoundException("Randevu bulunamadı");
        }
        return a;
    }

    /** Müşteriye açık işletme: sahibi e-postasını doğrulamamışsa yokmuş gibi davranılır. */
    private Business findPublishedBusiness(String slug) {
        Business b = findBusiness(slug);
        if (!b.isPublished()) throw new ResourceNotFoundException("İşletme bulunamadı");
        return b;
    }

    private static Optional<Staff> ownerOf(Business b) {
        return b.getStaff().stream().filter(s -> s.isOwner() && s.isActive()).findFirst();
    }

    private Business findBusiness(String slug) {
        return businessRepository.findBySlug(slug)
                .orElseThrow(() -> new ResourceNotFoundException("İşletme bulunamadı"));
    }

    private Appointment newAppointment(Business b, Staff staff, List<SaloonService> services,
                                       LocalDateTime start, int duration, BigDecimal price) {
        Appointment a = new Appointment();
        a.setBusiness(b);
        a.setStaff(staff);
        a.setServices(new ArrayList<>(services));
        a.setStartTime(start);
        a.setEndTime(start.plusMinutes(duration));
        a.setDurationMinutes(duration);
        a.setTotalPrice(price);
        a.setManageToken(UUID.randomUUID().toString().replace("-", ""));
        return a;
    }

    /** Hizmetler bu işletmeye ait ve aktif olmalı. */
    private List<SaloonService> resolveServices(Business b, List<Long> ids) {
        if (ids == null || ids.isEmpty()) throw new BadRequestException("En az bir hizmet seçmelisiniz");
        Set<Long> unique = new LinkedHashSet<>(ids);
        List<SaloonService> found = serviceRepository.findByBusinessIdAndIdIn(b.getId(), unique);
        if (found.size() != unique.size() || found.stream().anyMatch(s -> !s.isActive())) {
            throw new BadRequestException("Seçilen hizmetlerden biri bulunamadı");
        }
        // Kombo ile içindeki hizmet birlikte seçilirse fiyat ve süre iki kez sayılır.
        for (SaloonService combo : found) {
            for (SaloonService part : found) {
                if (combo.getIncludedServiceIds().contains(part.getId())) {
                    throw new BadRequestException(combo.getName() + " zaten " + part.getName() + " içeriyor; ikisi birlikte seçilemez");
                }
            }
        }
        return found;
    }

    /** İstenen berber (ya da "fark etmez" ise tüm aktif berberler) içinden seçilen hizmetlerin hepsini yapabilenler. */
    private List<Staff> eligibleStaff(Business b, Long staffId, List<SaloonService> services) {
        if (staffId != null) {
            Staff s = staffRepository.findByIdAndBusinessId(staffId, b.getId())
                    .filter(Staff::isActive)
                    .orElseThrow(() -> new ResourceNotFoundException("Personel bulunamadı"));
            for (SaloonService svc : services) {
                if (!s.canPerform(svc)) {
                    throw new BadRequestException(s.getFullName() + " bu hizmeti vermiyor: " + svc.getName());
                }
            }
            return List.of(s);
        }
        return staffRepository.findByBusinessIdAndActiveTrueOrderBySortOrderAscIdAsc(b.getId()).stream()
                .filter(s -> services.stream().allMatch(s::canPerform))
                .toList();
    }

    private List<SlotResponse> mergeSlots(List<Staff> staff, LocalDate date, int duration) {
        TreeMap<LocalTime, List<Long>> map = new TreeMap<>();
        // Tüm çalışanlar için tek toplu sorgu (çalışan başına sorgu yok)
        availability.freeSlotsByStaff(staff, date, duration).forEach((staffId, times) -> {
            for (LocalTime t : times) {
                map.computeIfAbsent(t, k -> new ArrayList<>()).add(staffId);
            }
        });
        return map.entrySet().stream().map(e -> new SlotResponse(e.getKey(), e.getValue())).toList();
    }

    /**
     * Müşteri bu randevuyu online iptal edebilir mi?
     *
     * <p>{@code cancelMinHours} ("son 2 saat içinde iptal edilemez") yalnız ONAYLANMIŞ randevu için
     * anlamlıdır: kural, berberin son anda boş kalmasını önlemek için var. Onay bekleyen (PENDING)
     * istek saati zaten kilitlemiyor — bu yüzden müşteri saatine 1 saat kala da isteğini geri
     * çekebilmeli. Eskiden kural PENDING'e de uygulanıyordu; müşteri vazgeçtiği isteği iptal
     * edemiyor, istek zaman aşımıyla otomatik düşüyor ve müşteri "işletme yanıt vermedi" görüyordu.
     */
    private boolean isCancellable(Appointment a) {
        if (!a.getStatus().isActive()) return false;
        LocalDateTime now = LocalDateTime.now(clock);
        if (a.getStatus() == AppointmentStatus.PENDING) return a.getStartTime().isAfter(now);
        return a.getStartTime().isAfter(now.plusHours(props.cancelMinHours()));
    }

    /**
     * Gün neden seçilemiyor (T5): müşteri mesai bitince "dolu" yerine "mesai bitti" görsün.
     * Ek sorgu yapmaz; çalışma penceresi bellekte hesaplanır.
     */
    private String dayReason(List<Staff> staff, LocalDate date, int free, boolean bookable, int minutes) {
        if (free > 0) return null;
        if (!bookable) return DayAvailabilityResponse.UNAVAILABLE;
        List<AvailabilityService.Window> windows = staff.stream()
                .map(s -> availability.workingWindow(s, date))
                .flatMap(Optional::stream)
                .toList();
        if (windows.isEmpty()) return DayAvailabilityResponse.CLOSED;
        LocalDateTime latestStart = LocalDateTime.now(clock).plusMinutes(minutes);
        if (date.equals(today()) && windows.stream().allMatch(w -> w.close().isBefore(latestStart))) {
            return DayAvailabilityResponse.ENDED;
        }
        return DayAvailabilityResponse.FULL;
    }

    private boolean withinBookingWindow(LocalDate date) {
        LocalDate today = today();
        return date != null && !date.isBefore(today) && !date.isAfter(today.plusDays(props.bookingWindowDays()));
    }

    /**
     * Online isteğin tuttuğu süre: hizmet sürelerinin toplamı (en az {@link #MIN_DURATION_MINUTES}).
     * Süresi girilmemiş hizmet toplama katılmaz; hiçbirinde süre yoksa {@link #DEFAULT_REQUEST_MINUTES}.
     */
    public static int requestMinutes(List<SaloonService> services) {
        int total = services.stream().map(SaloonService::getDurationMinutes)
                .filter(m -> m != null && m > 0).mapToInt(Integer::intValue).sum();
        return total == 0 ? DEFAULT_REQUEST_MINUTES : Math.max(MIN_DURATION_MINUTES, total);
    }

    private static BigDecimal totalPrice(List<SaloonService> services) {
        return services.stream().map(SaloonService::getPrice).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }
}
