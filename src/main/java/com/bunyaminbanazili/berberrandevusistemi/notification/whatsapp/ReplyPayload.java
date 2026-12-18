package com.bunyaminbanazili.berberrandevusistemi.notification.whatsapp;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Optional;

/**
 * Müşteri düğme cevabının (quick reply payload) imzalı değeri; webhook istemciden gelen kimliğe güvenmesin diye.
 */
public final class ReplyPayload {

    private static final String PREFIX = "R1";
    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final int SIGNATURE_LENGTH = 22;

    /** 'Bildirim istemiyorum' düğmesinin payload'ı. İmzasız: yalnız gönderen numarayı listeden çıkarır, başka bir şeye dokunmaz. */
    public static final String OPT_OUT = "OPT_OUT";

    private ReplyPayload() {}

    public enum Action { GELIYORUM, GELEMIYORUM, BASKA_GUN }

    public record Parsed(long appointmentId, Action action, LocalDateTime appointmentStart) {}

    /** "R1.{id}.{ACTION}.{start epoch saniye, UTC}.{imza}" ; imza = HMAC-SHA256(secret, ilk 4 parca '.' ile birlesik) Base64 URL (padding yok) ilk 22 karakter. */
    public static String create(String secret, long appointmentId, Action action, LocalDateTime start) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("ReplyPayload imza anahtarı boş olamaz");
        }
        long epoch = start.toEpochSecond(ZoneOffset.UTC);
        String data = PREFIX + "." + appointmentId + "." + action.name() + "." + epoch;
        String signature = sign(secret, data);
        return data + "." + signature;
    }

    /** Gecersiz, bozuk ya da imzasi tutmayan payload icin Optional.empty(); imza karsilastirmasi MessageDigest.isEqual ile. */
    public static Optional<Parsed> parse(String secret, String payload) {
        if (secret == null || secret.isBlank() || payload == null || payload.isBlank()) {
            return Optional.empty();
        }
        String[] parts = payload.split("\\.");
        if (parts.length != 5) {
            return Optional.empty();
        }
        if (!PREFIX.equals(parts[0])) {
            return Optional.empty();
        }
        long appointmentId;
        try {
            appointmentId = Long.parseLong(parts[1]);
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
        Action action;
        try {
            action = Action.valueOf(parts[2]);
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
        long epoch;
        try {
            epoch = Long.parseLong(parts[3]);
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
        String data = parts[0] + "." + parts[1] + "." + parts[2] + "." + parts[3];
        String expected = sign(secret, data);
        byte[] expectedBytes = expected.getBytes(StandardCharsets.UTF_8);
        byte[] actualBytes = parts[4].getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(expectedBytes, actualBytes)) {
            return Optional.empty();
        }
        LocalDateTime start = LocalDateTime.ofEpochSecond(epoch, 0, ZoneOffset.UTC);
        return Optional.of(new Parsed(appointmentId, action, start));
    }

    private static String sign(String secret, String data) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM));
            byte[] raw = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            String encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
            return encoded.substring(0, Math.min(SIGNATURE_LENGTH, encoded.length()));
        } catch (Exception e) {
            throw new IllegalStateException("ReplyPayload imzası hesaplanamadı", e);
        }
    }
}
