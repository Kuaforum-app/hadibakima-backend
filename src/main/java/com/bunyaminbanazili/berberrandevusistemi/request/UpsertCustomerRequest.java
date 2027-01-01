package com.bunyaminbanazili.berberrandevusistemi.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpsertCustomerRequest(
        @NotBlank(message = "Ad soyad zorunludur")
        @Size(max = 120, message = "Ad soyad en fazla 120 karakter olabilir")
        String fullName,

        @NotBlank(message = "Telefon numarası zorunludur")
        String phone,

        @Size(max = 500, message = "Not en fazla 500 karakter olabilir")
        String note
) {}
