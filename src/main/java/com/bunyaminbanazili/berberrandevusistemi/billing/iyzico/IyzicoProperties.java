package com.bunyaminbanazili.berberrandevusistemi.billing.iyzico;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * iyzico Abonelik API ayarları.
 *
 * @param enabled   Özellik açık mı
 * @param apiKey    API anahtarı
 * @param secretKey Gizli anahtar
 * @param merchantId Satıcı kimliği
 * @param baseUrl   API taban adresi
 */
@ConfigurationProperties(prefix = "app.iyzico")
public record IyzicoProperties(boolean enabled, String apiKey, String secretKey,
                               String merchantId, String baseUrl) {

    /**
     * İstemci aktif mi? {@code enabled} true VE tüm alanlar dolu olmalı.
     */
    public boolean active() {
        return enabled
                && apiKey != null && !apiKey.isBlank()
                && secretKey != null && !secretKey.isBlank()
                && merchantId != null && !merchantId.isBlank()
                && baseUrl != null && !baseUrl.isBlank();
    }

    @Override
    public String toString() {
        return "IyzicoProperties[enabled=" + enabled
                + ", apiKey=***, secretKey=***, merchantId=***, baseUrl=" + baseUrl + "]";
    }
}
