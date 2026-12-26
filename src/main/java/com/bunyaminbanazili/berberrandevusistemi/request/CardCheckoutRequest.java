package com.bunyaminbanazili.berberrandevusistemi.request;

import com.bunyaminbanazili.berberrandevusistemi.enums.BillingPeriod;
import com.bunyaminbanazili.berberrandevusistemi.enums.InvoiceType;
import com.bunyaminbanazili.berberrandevusistemi.enums.SubscriptionPlan;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Kart aboneliği formu. Kimlik numarası yalnız iyzico'ya iletilir, saklanmaz.
 */
public record CardCheckoutRequest(
        @NotNull(message = "Paket seçin") SubscriptionPlan plan,
        @NotNull(message = "Ödeme dönemini seçin") BillingPeriod period,
        @NotBlank(message = "Ad boş bırakılamaz") @Size(max = 50) String firstName,
        @NotBlank(message = "Soyad boş bırakılamaz") @Size(max = 50) String lastName,
        @NotBlank(message = "Telefon boş bırakılamaz") @Size(max = 20) String phone,
        @NotNull(message = "TC kimlik numarası 11 rakam olmalı")
        @Pattern(regexp = "[1-9][0-9]{10}", message = "TC kimlik numarası 11 rakam olmalı") String identityNumber,
        @NotBlank(message = "Fatura adresi boş bırakılamaz") @Size(max = 300) String address,
        @NotBlank(message = "İl boş bırakılamaz") @Size(max = 50) String city,
        InvoiceType invoiceType,
        @Size(max = 200) String companyTitle,
        String taxNumber,
        @Size(max = 100) String taxOffice,
        @AssertTrue(message = "Ön bilgilendirmeyi ve sözleşmeyi onaylayın") boolean termsAccepted) {

    @Override
    public String toString() {
        return "CardCheckoutRequest[***]";
    }
}
