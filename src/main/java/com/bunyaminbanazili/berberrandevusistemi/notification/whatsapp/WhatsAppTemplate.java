package com.bunyaminbanazili.berberrandevusistemi.notification.whatsapp;

import java.util.List;

/**
 * WhatsApp şablon mesajı verisi.
 *
 * @param to                  Alıcı telefonu (PhoneUtil.normalize çıktısı: Türkiye "5XXXXXXXXX", yurt dışı "+49...")
 * @param name                Şablon adı (Meta onaylı)
 * @param bodyParams          Gövde değişkenleri ({{1}}, {{2}}... sırasıyla)
 * @param quickReplyPayloads  Hızlı cevap buton payload'ları, buton sırasına göre (index 0,1,2...)
 * @param urlButtonParam      URL butonu varsa değişken sonek (örn. randevu token); null olabilir
 */
public record WhatsAppTemplate(String to, String name, List<String> bodyParams,
                                List<String> quickReplyPayloads, String urlButtonParam) {

    public WhatsAppTemplate {
        bodyParams = bodyParams == null ? List.of() : List.copyOf(bodyParams);
        quickReplyPayloads = quickReplyPayloads == null ? List.of() : List.copyOf(quickReplyPayloads);
    }
}
