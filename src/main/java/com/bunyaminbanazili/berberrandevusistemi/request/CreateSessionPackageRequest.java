package com.bunyaminbanazili.berberrandevusistemi.request;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;

public record CreateSessionPackageRequest(
        @NotBlank(message = "Müşteri adı boş bırakılamaz")
        @Size(max = 120, message = "Müşteri adı en fazla 120 karakter olabilir")
        String customerName,

        @NotBlank(message = "Telefon numarası boş bırakılamaz")
        @Size(max = 30, message = "Telefon numarası çok uzun")
        String customerPhone,

        @NotBlank(message = "Paket adı boş bırakılamaz")
        @Size(max = 140, message = "Paket adı en fazla 140 karakter olabilir")
        String title,

        Long serviceId,

        @NotNull(message = "Toplam seans sayısı zorunludur")
        @Min(value = 1, message = "En az 1 seans olmalıdır")
        @Max(value = 100, message = "En fazla 100 seans olabilir")
        Integer totalSessions,

        @DecimalMin(value = "0.00", message = "Tutar negatif olamaz")
        BigDecimal totalPrice,

        @DecimalMin(value = "0.00", message = "Ödenen tutar negatif olamaz")
        BigDecimal paidAmount,

        LocalDate expiresOn,

        @Size(max = 500, message = "Not en fazla 500 karakter olabilir")
        String note
) {
}
