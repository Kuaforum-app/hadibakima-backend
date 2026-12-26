package com.bunyaminbanazili.berberrandevusistemi.billing;

import com.bunyaminbanazili.berberrandevusistemi.entity.InvoiceProfile;
import com.bunyaminbanazili.berberrandevusistemi.enums.InvoiceType;
import com.bunyaminbanazili.berberrandevusistemi.repository.InvoiceProfileRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class InvoiceProfileTest extends CardSubscriptionTestBase {

    @Autowired
    InvoiceProfileRepository invoiceProfiles;

    private static String sirketBody(String companyTitle, String taxNumber, String taxOffice) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"plan\":\"BASLANGIC\",\"period\":\"AYLIK\",");
        sb.append("\"firstName\":\"Ayşe\",\"lastName\":\"Yılmaz\",\"phone\":\"0532 123 45 67\",");
        sb.append("\"identityNumber\":\"10000000146\",\"address\":\"Kadıköy Mah. No:1\",");
        sb.append("\"city\":\"İstanbul\",\"invoiceType\":\"SIRKET\",");
        if (companyTitle != null) {
            sb.append("\"companyTitle\":\"").append(companyTitle).append("\",");
        }
        if (taxNumber != null) {
            sb.append("\"taxNumber\":\"").append(taxNumber).append("\",");
        }
        if (taxOffice != null) {
            sb.append("\"taxOffice\":\"").append(taxOffice).append("\",");
        }
        sb.append("\"termsAccepted\":true}");
        return sb.toString();
    }

    private static String sahisBodyWithTax() {
        return "{\"plan\":\"BASLANGIC\",\"period\":\"AYLIK\","
                + "\"firstName\":\"Ayşe\",\"lastName\":\"Yılmaz\",\"phone\":\"0532 123 45 67\","
                + "\"identityNumber\":\"10000000146\",\"address\":\"Kadıköy Mah. No:1\","
                + "\"city\":\"İstanbul\",\"invoiceType\":\"SAHIS\","
                + "\"companyTitle\":\"Gönderilen Unvan\",\"taxNumber\":\"1234567890\","
                + "\"termsAccepted\":true}";
    }

    @Test
    void taxNumberAlgorithm() {
        assertTrue(TaxNumber.valid("1234567890"));
        assertFalse(TaxNumber.valid("1234567891"));
        assertFalse(TaxNumber.valid("123456789"));
        assertFalse(TaxNumber.valid(null));
    }

    @Test
    void oldBodyWithoutInvoiceTypeCreatesSahisProfile() throws Exception {
        checkoutRaw(form("BASLANGIC", "AYLIK")).andExpect(status().isOk());

        InvoiceProfile p = invoiceProfiles.findById(businessId).orElseThrow();
        assertEquals(InvoiceType.SAHIS, p.getType());
    }

    @Test
    void sirketProfileIsReturnedToAdmin() throws Exception {
        checkoutRaw(sirketBody("Örnek Ltd. Şti.", "1234567890", "Kadıköy"))
                .andExpect(status().isOk());

        JsonNode res = read(mvc.perform(get("/api/admin/businesses/" + businessId + "/invoice-profile")
                        .header("Authorization", admin))
                .andExpect(status().isOk()));

        assertEquals("SIRKET", res.get("type").asText());
        assertEquals("Örnek Ltd. Şti.", res.get("companyTitle").asText());
        assertEquals("1234567890", res.get("taxNumber").asText());
        assertEquals("Kadıköy", res.get("taxOffice").asText());
    }

    @Test
    void invalidSirketFieldsAreRejectedAndNoProfileIsCreated() throws Exception {
        checkoutRaw(sirketBody(null, "1234567890", "Kadıköy"))
                .andExpect(status().isBadRequest());
        checkoutRaw(sirketBody("Örnek Ltd. Şti.", "1234567891", "Kadıköy"))
                .andExpect(status().isBadRequest());
        checkoutRaw(sirketBody("Örnek Ltd. Şti.", "1234567890", null))
                .andExpect(status().isBadRequest());

        assertTrue(invoiceProfiles.findById(businessId).isEmpty());
    }

    @Test
    void sahisDoesNotStoreTaxNumber() throws Exception {
        checkoutRaw(sahisBodyWithTax()).andExpect(status().isOk());

        InvoiceProfile p = invoiceProfiles.findById(businessId).orElseThrow();
        assertEquals(InvoiceType.SAHIS, p.getType());
        assertNull(p.getCompanyTitle());
        assertNull(p.getTaxNumber());
    }

    @Test
    void ownerCannotReadInvoiceProfile() throws Exception {
        mvc.perform(get("/api/admin/businesses/" + businessId + "/invoice-profile")
                        .header("Authorization", owner))
                .andExpect(status().isForbidden());
    }

    @Test
    void missingProfileReturnsNoContent() throws Exception {
        mvc.perform(get("/api/admin/businesses/" + businessId + "/invoice-profile")
                        .header("Authorization", admin))
                .andExpect(status().isNoContent());
    }

    @Test
    void adminResponseDoesNotContainIdentityNumber() throws Exception {
        checkoutRaw(sirketBody("Örnek Ltd. Şti.", "1234567890", "Kadıköy"))
                .andExpect(status().isOk());

        String body = mvc.perform(get("/api/admin/businesses/" + businessId + "/invoice-profile")
                        .header("Authorization", admin))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertFalse(body.contains("10000000146"));
    }

    @Test
    void switchingFromSirketToSahisClearsCompanyTitleAndTaxNumber() throws Exception {
        checkoutRaw(sirketBody("Örnek Ltd. Şti.", "1234567890", "Kadıköy"))
                .andExpect(status().isOk());
        checkoutRaw(sahisBodyWithTax()).andExpect(status().isOk());

        InvoiceProfile p = invoiceProfiles.findById(businessId).orElseThrow();
        assertEquals(InvoiceType.SAHIS, p.getType());
        assertNull(p.getCompanyTitle());
        assertNull(p.getTaxNumber());
    }
}
