package com.bunyaminbanazili.berberrandevusistemi.response;

/** Hesap silmeden önce gösterilecek bilgi: silinince müşteriye haber gitmeyen ileri randevu sayısı. */
public record DeletionPreviewResponse(long upcomingAppointments) {}
