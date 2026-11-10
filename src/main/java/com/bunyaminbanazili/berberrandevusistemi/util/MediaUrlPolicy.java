package com.bunyaminbanazili.berberrandevusistemi.util;

import com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Pattern;

/**
 * İstemciden gelen medya adreslerinin denetimi.
 *
 * Neden: profil/galeri/portfolyo adresleri serbest metin olarak kaydediliyordu. Bir kullanıcı başka
 * işletmenin dosya adresini kendi profiline yazıp hesabını silerek o dosyayı sildirebiliyor, herkese
 * açık sayfaya dış adresli içerik koyabiliyor ve liste sınırlarını aşabiliyordu.
 *
 * Kural: yeni bir değer yalnız işletmenin KENDİ yüklediği dosya olabilir ("/uploads/{işletme}/{ad}.{uzantı}").
 * Önceden kayıtlı bir değer (ör. örnek işletmenin dış adresli görseli) değişmeden geri gönderilebilir.
 */
public final class MediaUrlPolicy {

    private static final Pattern FILE = Pattern.compile("^[A-Za-z0-9-]{1,80}\\.[a-z0-9]{2,5}$");
    /** Tam bağlantı (paylaşım linkindeki ?igsh=... eki atılır) ya da yalın kullanıcı adı (@ad / ad). */
    private static final Pattern INSTAGRAM_LINK = Pattern.compile(
            "^(?:https?://)?(?:www\\.)?instagram\\.com/([A-Za-z0-9._]{1,30})/?(?:\\?[^\\s]*)?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern INSTAGRAM_HANDLE = Pattern.compile("^@?([A-Za-z0-9._]{1,30})$");
    private static final String INVALID = "Geçersiz medya adresi";

    private MediaUrlPolicy() {
    }

    /** Adres tam olarak bu işletmenin yükleme klasöründeki bir dosyayı mı gösteriyor? */
    public static boolean isOwnUpload(Long businessId, String url) {
        if (businessId == null || url == null) return false;
        String prefix = "/uploads/" + businessId + "/";
        if (!url.startsWith(prefix)) return false;
        return FILE.matcher(url.substring(prefix.length())).matches();
    }

    /** Tek adres: boşsa null (alan temizlenir); değişmemişse aynen; yeniyse işletmenin kendi dosyası olmalı. */
    public static String requireMedia(Long businessId, String url, String current) {
        if (url == null || url.isBlank()) return null;
        if (url.equals(current)) return url;
        if (!isOwnUpload(businessId, url)) throw new BadRequestException(INVALID);
        return url;
    }

    /** Adres listesi: en fazla {@code max} öğe; her öğe ya zaten kayıtlı ya işletmenin kendi dosyası. Tekrarlar atılır. */
    public static List<String> requireMediaList(Long businessId, List<String> urls, Collection<String> current,
                                                int max, String what) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        for (String url : urls) {
            if (url == null || url.isBlank()) throw new BadRequestException(INVALID);
            if (!current.contains(url) && !isOwnUpload(businessId, url)) throw new BadRequestException(INVALID);
            out.add(url);
        }
        if (out.size() > max) throw new BadRequestException(what + " en fazla " + max + " olabilir");
        return new ArrayList<>(out);
    }

    /**
     * Instagram bağlantısı: boşsa null. "@ad", "instagram.com/ad" ve tam bağlantı kabul edilir ve hep
     * "https://instagram.com/ad" olarak saklanır; başka alan adı ya da şema (javascript: vb.) reddedilir.
     */
    public static String requireInstagram(String url) {
        if (url == null || url.isBlank()) return null;
        String trimmed = url.trim();
        var link = INSTAGRAM_LINK.matcher(trimmed);
        if (link.matches()) return "https://instagram.com/" + link.group(1);
        var handle = INSTAGRAM_HANDLE.matcher(trimmed);
        if (handle.matches()) return "https://instagram.com/" + handle.group(1);
        throw new BadRequestException("Instagram adresi https://instagram.com/kullaniciadi biçiminde olmalı");
    }
}
