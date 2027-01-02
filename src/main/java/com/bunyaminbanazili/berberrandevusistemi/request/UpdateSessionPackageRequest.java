package com.bunyaminbanazili.berberrandevusistemi.request;

import com.bunyaminbanazili.berberrandevusistemi.enums.SessionPackageStatus;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public record UpdateSessionPackageRequest(
        @Size(max = 140, message = "Paket adı en fazla 140 karakter olabilir")
        String title,

        @Min(value = 1, message = "En az 1 seans olmalıdır")
        @Max(value = 100, message = "En fazla 100 seans olabilir")
        Integer totalSessions,

        @DecimalMin(value = "0.00", message = "Tutar negatif olamaz")
        BigDecimal totalPrice,

        @DecimalMin(value = "0.00", message = "Ödenen tutar negatif olamaz")
        BigDecimal paidAmount,

        SessionPackageStatus status,

        LocalDate expiresOn,

        Boolean clearExpiresOn,

        @Size(max = 500, message = "Not en fazla 500 karakter olabilir")
        String note
) {
}
