package com.bunyaminbanazili.berberrandevusistemi.response;

import com.bunyaminbanazili.berberrandevusistemi.entity.InvoiceProfile;
import com.bunyaminbanazili.berberrandevusistemi.enums.InvoiceType;

import java.time.LocalDateTime;

public record InvoiceProfileResponse(
        InvoiceType type,
        String firstName,
        String lastName,
        String companyTitle,
        String taxNumber,
        String taxOffice,
        String phone,
        String address,
        String city,
        LocalDateTime updatedAt) {

    public static InvoiceProfileResponse from(InvoiceProfile p) {
        return new InvoiceProfileResponse(
                p.getType(),
                p.getFirstName(),
                p.getLastName(),
                p.getCompanyTitle(),
                p.getTaxNumber(),
                p.getTaxOffice(),
                p.getPhone(),
                p.getAddress(),
                p.getCity(),
                p.getUpdatedAt());
    }
}
