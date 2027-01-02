package com.bunyaminbanazili.berberrandevusistemi.request;

import com.bunyaminbanazili.berberrandevusistemi.enums.CashCategory;
import com.bunyaminbanazili.berberrandevusistemi.enums.CashEntryType;
import com.bunyaminbanazili.berberrandevusistemi.enums.CashPaymentMethod;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public record CreateCashEntryRequest(
        @NotNull(message = "Hareket türü seçilmelidir")
        CashEntryType entryType,

        @NotNull(message = "Kategori seçilmelidir")
        CashCategory category,

        @NotNull(message = "Ödeme yöntemi seçilmelidir")
        CashPaymentMethod paymentMethod,

        @NotNull(message = "Tutar girilmelidir")
        @DecimalMin(value = "0.01", message = "Tutar sıfırdan büyük olmalıdır")
        @DecimalMax(value = "9999999.99", message = "Tutar çok büyük")
        BigDecimal amount,

        LocalDate entryDate,

        @Size(max = 240, message = "Açıklama en fazla 240 karakter olabilir")
        String description
) {}
