package com.bunyaminbanazili.berberrandevusistemi.sms;

/** SMS'i fiilen gönderen taraf (sağlayıcı değişirse sadece bu arayüzün yeni bir uygulaması yazılır). */
public interface SmsGateway {
    /** Başarılıysa true. Hata fırlatmaz; randevu akışı SMS yüzünden bozulmamalı. */
    boolean send(SmsMessage message);
}
