package com.bunyaminbanazili.berberrandevusistemi.account;

/** E-postayı fiilen gönderen taraf (testlerde kayıt tutan sahte sürümle değiştirilir). */
public interface Mailer {
    void send(MailMessage message);
}
