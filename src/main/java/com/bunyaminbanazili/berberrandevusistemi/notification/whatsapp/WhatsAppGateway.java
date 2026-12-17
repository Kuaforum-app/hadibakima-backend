package com.bunyaminbanazili.berberrandevusistemi.notification.whatsapp;

import java.util.Optional;

/** WhatsApp gönderim arayüzü. */
public interface WhatsAppGateway {

    /**
     * Şablon mesajı gönderir.
     *
     * @param t şablon verisi
     * @return Meta mesaj kimliği (wamid...), gönderilmediyse {@code Optional.empty()}
     */
    Optional<String> send(WhatsAppTemplate t);
}
