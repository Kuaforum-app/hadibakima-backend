package com.bunyaminbanazili.berberrandevusistemi.util;

import com.bunyaminbanazili.berberrandevusistemi.entity.Appointment;
import com.bunyaminbanazili.berberrandevusistemi.entity.SaloonService;

import java.util.stream.Collectors;

/**
 * "Başka saat seç" linki (T10): müşteri reddedilen/düşen/iptal edilen isteğinden sonra işletmenin ana
 * sayfasına değil, aynı hizmetler (ve seçtiyse aynı personel) seçili halde saat seçimine döner.
 *
 * <p>Biçim: {@code /b/{slug}?s=1,2&p=3}. {@code s} hizmet kimlikleri, {@code p} müşterinin seçtiği personel
 * ("fark etmez" dediyse yok). Parametreler kısa: link SMS'e giriyor, her karakter maliyet.
 * Web bu parametreleri okumuyorsa yalnız işletme sayfası açılır (geriye uyumlu).</p>
 */
public final class RebookLink {

    private RebookLink() {
    }

    /** Göreli yol (PWA içi yönlendirme ve yanıt alanı için). */
    public static String path(Appointment a) {
        StringBuilder sb = new StringBuilder("/b/").append(a.getBusiness().getSlug());
        String services = a.getServices().stream()
                .map(SaloonService::getId)
                .map(String::valueOf)
                .collect(Collectors.joining(","));
        if (!services.isEmpty()) sb.append("?s=").append(services);
        if (a.isStaffAssigned() && a.getStaff() != null && a.getStaff().getId() != null) {
            sb.append(services.isEmpty() ? "?p=" : "&p=").append(a.getStaff().getId());
        }
        return sb.toString();
    }
}
