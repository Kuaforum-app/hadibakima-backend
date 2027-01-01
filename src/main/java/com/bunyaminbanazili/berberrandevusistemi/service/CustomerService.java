package com.bunyaminbanazili.berberrandevusistemi.service;

import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.entity.Customer;
import com.bunyaminbanazili.berberrandevusistemi.exception.ForbiddenException;
import com.bunyaminbanazili.berberrandevusistemi.exception.ResourceNotFoundException;
import com.bunyaminbanazili.berberrandevusistemi.mapper.DtoMapper;
import com.bunyaminbanazili.berberrandevusistemi.repository.AppointmentRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.BusinessRepository;
import com.bunyaminbanazili.berberrandevusistemi.repository.CustomerRepository;
import com.bunyaminbanazili.berberrandevusistemi.request.UpsertCustomerRequest;
import com.bunyaminbanazili.berberrandevusistemi.response.AppointmentResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.CustomerDetailResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.CustomerDirectoryItemResponse;
import com.bunyaminbanazili.berberrandevusistemi.security.CustomUserDetails;
import com.bunyaminbanazili.berberrandevusistemi.util.PhoneUtil;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class CustomerService {

    private final AppointmentRepository appointmentRepository;
    private final CustomerRepository customerRepository;
    private final BusinessRepository businessRepository;
    private final PanelAccess access;
    private final DtoMapper dtoMapper;
    private final Clock clock;

    public CustomerService(AppointmentRepository appointmentRepository,
                           CustomerRepository customerRepository,
                           BusinessRepository businessRepository,
                           PanelAccess access,
                           DtoMapper dtoMapper,
                           Clock clock) {
        this.appointmentRepository = appointmentRepository;
        this.customerRepository = customerRepository;
        this.businessRepository = businessRepository;
        this.access = access;
        this.dtoMapper = dtoMapper;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<CustomerDirectoryItemResponse> directory(CustomUserDetails user, String q, String filter, Long staffId) {
        Long staffFilter = access.listFilterStaffId(user, staffId);
        LocalDateTime now = LocalDateTime.now(clock);

        List<Appointment> appts = appointmentRepository.findForCustomerDirectory(user.getBusinessId(), staffFilter);
        Map<String, List<Appointment>> grouped = appts.stream()
                .collect(Collectors.groupingBy(Appointment::getCustomerPhone));

        Map<String, Customer> savedByPhone = customerRepository.findByBusinessId(user.getBusinessId()).stream()
                .collect(Collectors.toMap(Customer::getPhone, c -> c, (a, b) -> a));

        Set<String> phones;
        if (staffFilter == null) {
            phones = new HashSet<>(grouped.keySet());
            phones.addAll(savedByPhone.keySet());
        } else {
            phones = new HashSet<>(grouped.keySet());
        }

        List<CustomerDirectoryItemResponse> items = new ArrayList<>();
        for (String phone : phones) {
            List<Appointment> list = grouped.getOrDefault(phone, Collections.emptyList());
            Customer saved = savedByPhone.get(phone);
            CustomerDirectoryItemResponse item = CustomerAnalytics.summarize(
                    phone,
                    saved != null ? saved.getFullName() : null,
                    saved != null ? saved.getNote() : null,
                    list, now, dtoMapper::manageUrl);
            items.add(item);
        }

        // Arama filtresi
        if (q != null && !q.isBlank()) {
            String query = q.trim().toLowerCase(Locale.forLanguageTag("tr"));
            items = items.stream().filter(item -> {
                String name = item.name() != null ? item.name().toLowerCase(Locale.forLanguageTag("tr")) : "";
                String phone = item.phone() != null ? item.phone() : "";
                String note = item.note() != null ? item.note().toLowerCase(Locale.forLanguageTag("tr")) : "";
                return name.contains(query) || phone.contains(query) || note.contains(query);
            }).collect(Collectors.toList());
        }

        // Durum filtresi
        if (filter != null && !filter.isBlank() && !"ALL".equalsIgnoreCase(filter)) {
            items = items.stream().filter(item -> {
                switch (filter.toUpperCase(Locale.ROOT)) {
                    case "UPCOMING":
                        return item.nextAppointmentId() != null;
                    case "DUE":
                        return item.overdueDays() != null && item.overdueDays() >= -7;
                    case "NO_SHOW":
                        return item.noShowCount() > 0;
                    default:
                        return true;
                }
            }).collect(Collectors.toList());
        }

        // Sıralama
        if ("UPCOMING".equalsIgnoreCase(filter)) {
            items.sort(Comparator.comparing(
                    CustomerDirectoryItemResponse::nextAppointmentStart,
                    Comparator.nullsLast(Comparator.naturalOrder())));
        } else if ("DUE".equalsIgnoreCase(filter)) {
            items.sort(Comparator.comparing(
                    CustomerDirectoryItemResponse::overdueDays,
                    Comparator.nullsLast(Comparator.reverseOrder())));
        } else {
            items.sort(Comparator
                    .<CustomerDirectoryItemResponse, Boolean>comparing(
                            item -> item.nextAppointmentStart() == null)
                    .thenComparing(
                            CustomerDirectoryItemResponse::nextAppointmentStart,
                            Comparator.nullsLast(Comparator.naturalOrder()))
                    .thenComparing(
                            CustomerDirectoryItemResponse::lastVisitAt,
                            Comparator.nullsLast(Comparator.reverseOrder()))
                    .thenComparing(
                            CustomerDirectoryItemResponse::name,
                            Comparator.nullsLast(Comparator.naturalOrder())));
        }

        return items;
    }

    @Transactional(readOnly = true)
    public CustomerDetailResponse detail(CustomUserDetails user, String rawPhone) {
        String phone = PhoneUtil.normalize(rawPhone);
        Long staffFilter = access.listFilterStaffId(user, null);

        List<Appointment> appts = appointmentRepository.findForCustomerDetail(user.getBusinessId(), staffFilter, phone);
        Customer saved = customerRepository.findByBusinessIdAndPhone(user.getBusinessId(), phone).orElse(null);

        if (appts.isEmpty() && (saved == null || staffFilter != null)) {
            throw new ResourceNotFoundException("Müşteri bulunamadı");
        }

        CustomerDirectoryItemResponse summary = CustomerAnalytics.summarize(
                phone,
                saved != null ? saved.getFullName() : null,
                saved != null ? saved.getNote() : null,
                appts, LocalDateTime.now(clock), dtoMapper::manageUrl);

        List<String> favs = CustomerAnalytics.favoriteServices(appts);
        List<AppointmentResponse> recent = appts.stream().limit(20).map(dtoMapper::toAppointment).toList();

        return new CustomerDetailResponse(summary, favs, recent);
    }

    @Transactional
    public CustomerDirectoryItemResponse upsert(CustomUserDetails user, UpsertCustomerRequest req) {
        String phone = PhoneUtil.normalize(req.phone());
        Business b = businessRepository.findById(user.getBusinessId())
                .orElseThrow(() -> new ResourceNotFoundException("İşletme bulunamadı"));

        Customer c = customerRepository.findByBusinessIdAndPhone(b.getId(), phone)
                .orElseGet(() -> {
                    Customer nc = new Customer();
                    nc.setBusiness(b);
                    nc.setPhone(phone);
                    return nc;
                });

        c.setFullName(req.fullName().trim());
        c.setNote(req.note() == null || req.note().isBlank() ? null : req.note().trim());
        customerRepository.save(c);

        Long staffFilter = access.listFilterStaffId(user, null);
        List<Appointment> appts = appointmentRepository.findForCustomerDetail(b.getId(), staffFilter, phone);

        return CustomerAnalytics.summarize(
                phone, c.getFullName(), c.getNote(), appts, LocalDateTime.now(clock), dtoMapper::manageUrl);
    }

    @Transactional
    public void delete(CustomUserDetails user, String rawPhone) {
        if (!user.isOwner()) {
            throw new ForbiddenException("Bu işlem yalnız işletme sahibi içindir");
        }
        String phone = PhoneUtil.normalize(rawPhone);
        customerRepository.deleteByBusinessIdAndPhone(user.getBusinessId(), phone);
    }
}
