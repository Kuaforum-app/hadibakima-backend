package com.bunyaminbanazili.berberrandevusistemi.sms;

/** Tek bir müşteriye gidecek SMS. phone: 5XXXXXXXXX biçiminde. */
public record SmsMessage(String phone, String text, String kind) {
}
