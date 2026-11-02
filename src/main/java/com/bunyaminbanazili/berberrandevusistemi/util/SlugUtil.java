package com.bunyaminbanazili.berberrandevusistemi.util;

import java.text.Normalizer;
import java.util.Locale;

/** "Usta Berber & Kuaför" -> "usta-berber-kuafor" */
public final class SlugUtil {

    private SlugUtil() {
    }

    public static String slugify(String text) {
        if (text == null) return "isletme";
        String s = text.toLowerCase(Locale.forLanguageTag("tr-TR"))
                .replace('ç', 'c').replace('ğ', 'g').replace('ı', 'i')
                .replace('ö', 'o').replace('ş', 's').replace('ü', 'u');
        s = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        s = s.replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        if (s.length() > 50) s = s.substring(0, 50).replaceAll("-+$", "");
        return s.isEmpty() ? "isletme" : s;
    }
}
