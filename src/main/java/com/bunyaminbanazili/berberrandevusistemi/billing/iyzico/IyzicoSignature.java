package com.bunyaminbanazili.berberrandevusistemi.billing.iyzico;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;

/** iyzico imza yardımcıları. */
final class IyzicoSignature {

    private static final String HMAC_ALG = "HmacSHA256";

    private IyzicoSignature() {
    }

    /**
     * IYZWSv2 Authorization başlığı üretir.
     * path sorgu kısmını içermemelidir. body null ise boş metin kullanılır.
     */
    static String authorization(String apiKey, String secretKey, String randomKey, String path, String body) {
        String payload = randomKey + path + (body == null ? "" : body);
        String signature = hmacHex(secretKey, payload);
        String raw = "apiKey:" + apiKey + "&randomKey:" + randomKey + "&signature:" + signature;
        String encoded = Base64.getEncoder().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
        return "IYZWSv2 " + encoded;
    }

    /**
     * Webhook bildirim imzasını doğrular. Header küçük veya büyük harfli hex olabilir.
     */
    static boolean validNotification(String merchantId, String secretKey, String eventType,
                                     String subscriptionRef, String orderRef, String customerRef,
                                     String header) {
        if (header == null || header.isBlank()) {
            return false;
        }
        if (merchantId == null || secretKey == null || eventType == null
                || subscriptionRef == null || orderRef == null || customerRef == null) {
            return false;
        }
        String message = merchantId + secretKey + eventType + subscriptionRef + orderRef + customerRef;
        String expected = hmacHex(secretKey, message);
        byte[] expectedBytes = expected.getBytes(StandardCharsets.UTF_8);
        byte[] actualBytes = header.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expectedBytes, actualBytes);
    }

    private static String hmacHex(String secretKey, String message) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALG);
            mac.init(new SecretKeySpec(secretKey.getBytes(StandardCharsets.UTF_8), HMAC_ALG));
            byte[] digest = mac.doFinal(message.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            throw new IllegalStateException("HMAC hesaplanamadı", e);
        }
    }
}
