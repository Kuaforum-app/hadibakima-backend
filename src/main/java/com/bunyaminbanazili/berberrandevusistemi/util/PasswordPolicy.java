package com.bunyaminbanazili.berberrandevusistemi.util;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;

/**
 * Güvenli şifre kuralları (sunucu tarafı; uygulama ve PWA aynı kuralları gösterir):
 * - 8-100 karakter, en az bir harf ve bir rakam
 * - çok yaygın şifreler olmaz (12345678, password1, qwerty123, sifre123 ...)
 * - aynı karakter art arda 4 kez olmaz (aaaa, 1111)
 * - 5 ve daha uzun sıralı dizi olmaz (12345, abcde, 54321)
 * - en fazla 72 bayt (bcrypt sınırı)
 */
public final class PasswordPolicy {

    public static final int MIN = 8;
    public static final int MAX = 100;

    private static final Set<String> COMMON = Set.of(
            "12345678", "123456789", "1234567890", "87654321", "11111111", "00000000", "12341234", "11223344",
            "password", "password1", "password123", "passw0rd", "qwerty12", "qwerty123", "qwertyui", "asdfghjk",
            "1q2w3e4r", "1q2w3e4r5t", "q1w2e3r4", "abc12345", "abcd1234", "a1b2c3d4", "iloveyou1",
            "sifre123", "şifre123", "sifre1234", "parola123", "parola12", "berber123", "berber12", "admin123",
            "galatasaray1", "fenerbahce1", "besiktas1", "trabzonspor1");

    private PasswordPolicy() {
    }

    /** Kurala uymuyorsa kullanıcıya gösterilecek açıklama, uyuyorsa null. */
    public static String problem(String pw) {
        if (pw == null || pw.length() < MIN) return "Şifre en az " + MIN + " karakter olmalı";
        if (pw.length() > MAX) return "Şifre en fazla " + MAX + " karakter olabilir";
        // bcrypt 72 bayt sınırı (Türkçe harfler UTF-8'de 2 bayt)
        if (pw.getBytes(StandardCharsets.UTF_8).length > 72) {
            return "Şifre çok uzun (Türkçe harfler 2 karakter sayılır); daha kısa bir şifre seçin";
        }
        boolean letter = pw.codePoints().anyMatch(Character::isLetter);
        boolean digit = pw.codePoints().anyMatch(Character::isDigit);
        if (!letter || !digit) return "Şifre en az bir harf ve bir rakam içermeli";
        String lower = pw.toLowerCase(Locale.forLanguageTag("tr-TR"));
        if (COMMON.contains(lower) || COMMON.contains(pw.toLowerCase(Locale.ROOT))) {
            return "Bu şifre çok yaygın ve kolay tahmin edilir; başka bir şifre seçin";
        }
        if (hasRepeat(lower, 4)) return "Aynı karakteri art arda 4 kez kullanmayın (ör. aaaa, 1111)";
        if (hasSequence(lower, 5)) return "Şifrede 12345, abcde gibi sıralı karakterler olmasın";
        return null;
    }

    private static boolean hasRepeat(String s, int n) {
        int run = 1;
        for (int i = 1; i < s.length(); i++) {
            run = s.charAt(i) == s.charAt(i - 1) ? run + 1 : 1;
            if (run >= n) return true;
        }
        return false;
    }

    /** Harf ya da rakamlarda artan veya azalan ardışık dizi (12345, abcde, 98765). */
    private static boolean hasSequence(String s, int n) {
        int up = 1;
        int down = 1;
        for (int i = 1; i < s.length(); i++) {
            char a = s.charAt(i - 1);
            char b = s.charAt(i);
            boolean sameKind = Character.isLetterOrDigit(a) && Character.isLetterOrDigit(b)
                    && Character.isDigit(a) == Character.isDigit(b);
            up = sameKind && b - a == 1 ? up + 1 : 1;
            down = sameKind && a - b == 1 ? down + 1 : 1;
            if (up >= n || down >= n) return true;
        }
        return false;
    }
}
