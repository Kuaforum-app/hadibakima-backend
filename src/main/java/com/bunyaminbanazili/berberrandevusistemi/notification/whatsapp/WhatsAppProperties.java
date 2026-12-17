package com.bunyaminbanazili.berberrandevusistemi.notification.whatsapp;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * WhatsApp Cloud API ayarları.
 *
 * @param enabled       Özellik açık mı
 * @param token         Meta erişim jetonu (Bearer)
 * @param phoneNumberId İşletme telefon numarası kimliği
 * @param appSecret     Uygulama gizli anahtarı (webhook doğrulama için)
 * @param verifyToken   Webhook doğrulama jetonu
 * @param apiVersion    Graph API sürümü (örn. "v23.0"); boşsa varsayılan kullanılır
 * @param language      Şablon dili (örn. "tr"); boşsa "tr" kullanılır
 */
@ConfigurationProperties(prefix = "app.whatsapp")
public record WhatsAppProperties(boolean enabled, String token, String phoneNumberId,
                                  String appSecret, String verifyToken, String apiVersion, String language) {

    /**
     * Gönderim aktif mi? {@code enabled} true VE token/phoneNumberId dolu olmalı.
     */
    public boolean active() {
        return enabled && token != null && !token.isBlank() && phoneNumberId != null && !phoneNumberId.isBlank();
    }

    /** API sürümü; boşsa "v23.0". */
    public String version() {
        return (apiVersion == null || apiVersion.isBlank()) ? "v23.0" : apiVersion.trim();
    }

    /** Şablon dili; boşsa "tr". */
    public String lang() {
        return (language == null || language.isBlank()) ? "tr" : language.trim();
    }
}
