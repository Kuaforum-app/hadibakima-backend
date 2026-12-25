package com.bunyaminbanazili.berberrandevusistemi.billing;

/** Kaydı hemen iyzico ile eşitle (iptal istendi ya da iyzico bildirim gönderdi); veritabanı işlemi bitince çalışır. */
public record CardSyncRequested(Long id) {
}
