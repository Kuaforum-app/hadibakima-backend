package com.bunyaminbanazili.berberrandevusistemi.account;

/** Gönderilecek düz metin e-posta. */
public record MailMessage(String to, String subject, String body) {
}
