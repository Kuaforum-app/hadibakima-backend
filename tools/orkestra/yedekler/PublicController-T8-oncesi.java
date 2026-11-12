package com.bunyaminbanazili.berberrandevusistemi.controller;

import com.bunyaminbanazili.berberrandevusistemi.request.PublicBookingRequest;
import com.bunyaminbanazili.berberrandevusistemi.response.DayAvailabilityResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.PublicAppointmentResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.PublicBusinessResponse;
import com.bunyaminbanazili.berberrandevusistemi.response.SlotResponse;
import com.bunyaminbanazili.berberrandevusistemi.service.AppointmentService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/**
 * Müşteri PWA'sı (giriş yok). QR kod -> {publicBaseUrl}/b/{slug} sayfası bu adresleri kullanır.
 * Akış: işletmeyi getir -> hizmet seç -> berber seç (veya fark etmez) -> gün seç -> saat seç -> ad/telefon -> randevu.
 */
@RestController
@RequestMapping("/api/public")
public class PublicController {

    private final AppointmentService appointmentService;

    public PublicController(AppointmentService appointmentService) {
        this.appointmentService = appointmentService;
    }

    @GetMapping("/businesses/{slug}")
    public PublicBusinessResponse business(@PathVariable String slug) {
        return appointmentService.getPublicBusiness(slug);
    }

    /** Örn: /availability?date=2026-11-05&serviceIds=1,2&staffId=3 (staffId yoksa "fark etmez"). */
    @GetMapping("/businesses/{slug}/availability")
    public List<SlotResponse> slots(@PathVariable String slug,
                                    @RequestParam List<Long> serviceIds,
                                    @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                    @RequestParam(required = false) Long staffId) {
        return appointmentService.getPublicSlots(slug, staffId, serviceIds, date);
    }

    /** Takvimde hangi günler dolu/boş: /availability/days?serviceIds=1&days=14 */
    @GetMapping("/businesses/{slug}/availability/days")
    public List<DayAvailabilityResponse> days(@PathVariable String slug,
                                              @RequestParam List<Long> serviceIds,
                                              @RequestParam(required = false) Long staffId,
                                              @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                              @RequestParam(defaultValue = "14") int days) {
        return appointmentService.getPublicDays(slug, staffId, serviceIds, from, days);
    }

    @PostMapping("/businesses/{slug}/appointments")
    @ResponseStatus(HttpStatus.CREATED)
    public PublicAppointmentResponse book(@PathVariable String slug, @Valid @RequestBody PublicBookingRequest request) {
        return appointmentService.createPublic(slug, request);
    }

    /** Müşterinin randevu linki: {publicBaseUrl}/r/{token} sayfası bunu çağırır. */
    @GetMapping("/appointments/{token}")
    public PublicAppointmentResponse appointment(@PathVariable String token) {
        return appointmentService.getByToken(token);
    }

    @PostMapping("/appointments/{token}/cancel")
    public PublicAppointmentResponse cancel(@PathVariable String token) {
        return appointmentService.cancelByToken(token);
    }
}
