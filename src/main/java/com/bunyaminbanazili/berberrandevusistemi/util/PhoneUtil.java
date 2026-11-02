package com.bunyaminbanazili.berberrandevusistemi.util;

import com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException;

/**
 * Müşteri cep telefonlarını tek biçime çevirir.
 * - Türkiye: 5XXXXXXXXX (10 hane; "0532 123 45 67", "+90 532 123 4567", "5321234567" hepsi aynı sonucu verir)
 * - Diğer ülkeler: +ÜLKEKODU NUMARA, boşluksuz (ör. "+49 151 2345 6789" → "+4915123456789"); 8-15 hane (E.164)
 */
public final class PhoneUtil {

    private PhoneUtil() {
    }

    public static String normalize(String raw) {
        if (raw == null || raw.isBlank()) throw new BadRequestException("Telefon numarası boş bırakılamaz");
        String trimmed = raw.trim();
        String digits = trimmed.replaceAll("\\D", "");
        boolean international = trimmed.startsWith("+") || digits.startsWith("00");
        if (international) {
            String d = digits.startsWith("00") ? digits.substring(2) : digits;
            if (d.startsWith("90")) return turkish(d.substring(2));
            if (d.length() < 8 || d.length() > 15 || d.startsWith("0")) {
                throw new BadRequestException("Geçerli bir telefon numarası giriniz (ülke kodu + numara)");
            }
            return "+" + d;
        }
        if (digits.length() == 12 && digits.startsWith("90")) digits = digits.substring(2);
        return turkish(digits);
    }

    /** Boşsa null döner, doluysa normalize eder. */
    public static String normalizeOptional(String raw) {
        if (raw == null || raw.isBlank()) return null;
        return normalize(raw);
    }

    /** Türkiye numarası mı (SMS sağlayıcısı sadece yurt içine gönderir). */
    public static boolean isTurkish(String normalized) {
        return normalized != null && !normalized.startsWith("+");
    }

    private static String turkish(String digits) {
        String d = digits;
        if (d.length() == 11 && d.startsWith("0")) d = d.substring(1);
        if (d.length() != 10 || !d.startsWith("5")) {
            throw new BadRequestException("Geçerli bir cep telefonu numarası giriniz (5XX XXX XX XX)");
        }
        return d;
    }
}
