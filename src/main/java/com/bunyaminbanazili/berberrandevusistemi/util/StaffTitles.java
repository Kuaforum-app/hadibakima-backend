package com.bunyaminbanazili.berberrandevusistemi.util;

import com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException;

import java.util.List;
import java.util.Locale;

/** Personel ünvanları: hazır liste ve kanonik yazım. */
public final class StaffTitles {

    public static final String OWNER_TITLE = "İşletme sahibi";

    public static final List<String> ALLOWED = List.of(
            "Personel",
            "Kıdemli personel",
            "Usta",
            "Kalfa",
            "Çırak",
            "Kuaför",
            "Stilist",
            "Renk uzmanı",
            "Güzellik uzmanı",
            "Estetisyen",
            "Manikür uzmanı",
            "Makyaj uzmanı",
            "Masaj terapisti"
    );

    private StaffTitles() {
    }

    /**
     * Ünvanı hazır listeye göre doğrular ve kanonik yazımını döndürür.
     * null ise null; boşsa "" döner (çağıran boş stringi null'a çevirir).
     * "İşletme sahibi" yalnız {@code owner} true ise kabul edilir.
     */
    public static String normalize(String title, boolean owner) {
        if (title == null) return null;
        String trimmed = title.trim();
        if (trimmed.isEmpty()) return "";
        String lower = trimmed.toLowerCase(new Locale("tr", "TR"));
        if ("berber".equals(lower)) return "Kuaför"; // eski uygulama hâlâ "Berber" gönderebilir
        for (String allowed : ALLOWED) {
            if (allowed.toLowerCase(new Locale("tr", "TR")).equals(lower)) {
                return allowed;
            }
        }
        if (OWNER_TITLE.toLowerCase(new Locale("tr", "TR")).equals(lower)) {
            if (owner) return OWNER_TITLE;
            throw new BadRequestException("'İşletme sahibi' ünvanı yalnız işletme sahibine verilebilir");
        }
        throw new BadRequestException("Geçersiz ünvan; listeden seçin");
    }
}
