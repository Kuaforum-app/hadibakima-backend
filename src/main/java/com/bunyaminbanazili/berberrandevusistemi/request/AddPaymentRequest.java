package com.bunyaminbanazili.berberrandevusistemi.request;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;

public record AddPaymentRequest(
        @NotNull(message = "Tutar boş olamaz")
        @DecimalMin(value = "0.01", message = "Tutar 0'dan büyük olmalı")
        @DecimalMax(value = "1000000", message = "Tutar çok büyük")
        BigDecimal amount,

        @NotNull(message = "Ödeme tarihi boş olamaz")
        @PastOrPresent(message = "Ödeme tarihi ileri bir tarih olamaz")
        LocalDate paidOn,

        @NotBlank(message = "Ödeme yolu boş olamaz")
        @Pattern(regexp = "HAVALE|NAKIT|KART|DIGER", message = "Ödeme yolu HAVALE, NAKIT, KART ya da DIGER olmalı")
        String method,

        @Size(max = 500)
        String note,

        @Min(1)
        @Max(10)
        Integer extendYears,

        @Min(1)
        @Max(12)
        Integer extendMonths
) {
}
