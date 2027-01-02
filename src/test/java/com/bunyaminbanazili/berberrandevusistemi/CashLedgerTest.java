package com.bunyaminbanazili.berberrandevusistemi;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties",
        properties = "app.email-verification-required=false")
class CashLedgerTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Test
    void crudSummaryWithPackageReceivableAndCategoryValidation() throws Exception {
        String owner = registerOwner("Kasa Salon");
        LocalDate today = LocalDate.now();

        // Aktif seans paketi: 4000 toplam, 1500 ödenen -> 2500 bekleyen alacak
        String pkgBody = """
                {
                  "customerName": "Zeynep Kaya",
                  "customerPhone": "0533 111 22 33",
                  "title": "Cilt Bakım Paketi",
                  "totalSessions": 4,
                  "totalPrice": 4000,
                  "paidAmount": 1500
                }
                """;
        mvc.perform(post("/api/panel/packages")
                        .header("Authorization", "Bearer " + owner)
                        .contentType(MediaType.APPLICATION_JSON).content(pkgBody))
                .andExpect(status().isCreated());

        // Uyumsuz tür + kategori reddedilir (INCOME + RENT -> 400)
        mvc.perform(post("/api/owner/cash")
                        .header("Authorization", "Bearer " + owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"entryType":"INCOME","category":"RENT","paymentMethod":"CASH","amount":1000}
                                """))
                .andExpect(status().isBadRequest());

        // Gelir ekle (Ürün satışı 850 Kart)
        JsonNode inc = read(mvc.perform(post("/api/owner/cash")
                        .header("Authorization", "Bearer " + owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "entryType": "INCOME",
                                  "category": "PRODUCT_SALE",
                                  "paymentMethod": "CARD",
                                  "amount": 850,
                                  "entryDate": "%s",
                                  "description": "Şampuan ve serum"
                                }
                                """.formatted(today)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.amount").value(850))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        long incId = inc.get("id").asLong();

        // Gider ekle (Malzeme 300 Nakit)
        JsonNode exp = read(mvc.perform(post("/api/owner/cash")
                        .header("Authorization", "Bearer " + owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "entryType": "EXPENSE",
                                  "category": "SUPPLIES",
                                  "paymentMethod": "CASH",
                                  "amount": 300,
                                  "entryDate": "%s",
                                  "description": "Boya siparişi"
                                }
                                """.formatted(today)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        long expId = exp.get("id").asLong();

        // Özet doğrula: manualIncome=850, totalExpense=300, netCash=550, pendingPackageReceivable=2500
        mvc.perform(get("/api/owner/cash?from=" + today + "&to=" + today)
                        .header("Authorization", "Bearer " + owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.manualIncome").value(850))
                .andExpect(jsonPath("$.totalExpense").value(300))
                .andExpect(jsonPath("$.netCash").value(550))
                .andExpect(jsonPath("$.pendingPackageReceivable").value(2500))
                .andExpect(jsonPath("$.pendingPackageCount").value(1))
                .andExpect(jsonPath("$.expenseByCategory[0].category").value("SUPPLIES"))
                .andExpect(jsonPath("$.expenseByCategory[0].total").value(300))
                .andExpect(jsonPath("$.entries.length()").value(2));

        // Güncelleme
        mvc.perform(patch("/api/owner/cash/" + expId)
                        .header("Authorization", "Bearer " + owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amount": 400, "description": "Boya + oksidan"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amount").value(400))
                .andExpect(jsonPath("$.description").value("Boya + oksidan"));

        // Silme
        mvc.perform(delete("/api/owner/cash/" + incId)
                        .header("Authorization", "Bearer " + owner))
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/owner/cash?from=" + today + "&to=" + today)
                        .header("Authorization", "Bearer " + owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.manualIncome").value(0))
                .andExpect(jsonPath("$.totalExpense").value(400))
                .andExpect(jsonPath("$.netCash").value(-400))
                .andExpect(jsonPath("$.entries.length()").value(1));
    }

    @Test
    void tenantIsolationAndStaffForbidden() throws Exception {
        String ownerA = registerOwner("Kasa A");
        String ownerB = registerOwner("Kasa B");

        JsonNode created = read(mvc.perform(post("/api/owner/cash")
                        .header("Authorization", "Bearer " + ownerA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"entryType":"EXPENSE","category":"RENT","paymentMethod":"TRANSFER","amount":12000}
                                """))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
        long id = created.get("id").asLong();

        // Başka işletme göremez / güncelleyemez / silemez
        mvc.perform(patch("/api/owner/cash/" + id)
                        .header("Authorization", "Bearer " + ownerB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amount": 1}
                                """))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/owner/cash/" + id)
                        .header("Authorization", "Bearer " + ownerB))
                .andExpect(status().isNotFound());

        // Çalışan (STAFF) /api/owner/cash uçlarına erişemez -> 403
        String staffEmail = "calisan-" + System.nanoTime() + "@test.app";
        mvc.perform(post("/api/owner/staff")
                        .header("Authorization", "Bearer " + ownerA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Can Usta",
                                  "email": "%s",
                                  "password": "Strong1!Password",
                                  "phoneNumber": "05341112233",
                                  "title": "Usta"
                                }
                                """.formatted(staffEmail)))
                .andExpect(status().isCreated());

        String staffToken = read(mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"Strong1!Password"}
                                """.formatted(staffEmail)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8))
                .get("accessToken").asText();

        mvc.perform(get("/api/owner/cash")
                        .header("Authorization", "Bearer " + staffToken))
                .andExpect(status().isForbidden());

        // İşletme hesabı silindiğinde kasa hareketleri FK hatası vermeden temizlenir
        mvc.perform(post("/api/panel/me/delete-account")
                        .header("Authorization", "Bearer " + ownerA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"kasa-sifre-9\"}"))
                .andExpect(status().isNoContent());
    }

    private String registerOwner(String businessName) throws Exception {
        long n = System.nanoTime();
        String body = """
                {
                  "businessName": "%s %d",
                  "fullName": "Sahip Test",
                  "email": "owner-%d@test.app",
                  "password": "kasa-sifre-9",
                  "phoneNumber": "05321112233",
                  "category": "GUZELLIK",
                  "audience": "KADIN"
                }
                """.formatted(businessName, n, n);
        String resp = mvc.perform(post("/api/auth/register-business")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return read(resp).get("accessToken").asText();
    }

    private JsonNode read(String s) throws Exception {
        return json.readTree(s);
    }
}
