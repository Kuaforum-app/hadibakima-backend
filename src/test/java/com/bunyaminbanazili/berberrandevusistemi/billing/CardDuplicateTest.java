package com.bunyaminbanazili.berberrandevusistemi.billing;

import com.bunyaminbanazili.berberrandevusistemi.entity.AdminAuditLog;
import com.bunyaminbanazili.berberrandevusistemi.repository.AdminAuditLogRepository;
import com.bunyaminbanazili.berberrandevusistemi.service.AdminAuditService;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CardDuplicateTest extends CardSubscriptionTestBase {

    @Autowired EntityManagerFactory emf;
    @Autowired AdminAuditLogRepository auditRepo;

    private String setupDuplicate() throws Exception {
        endsAt(DAY.plusDays(5), true);
        String token1 = checkout("PRO", "AYLIK");
        String token2 = checkout("PRO", "AYLIK");
        String sub1 = IYZICO.fill(token1);
        String sub2 = IYZICO.fill(token2);
        comeBack(token1);
        comeBack(token2);
        return sub2;
    }

    private JsonNode overview() throws Exception {
        return read(mvc.perform(get("/api/admin/overview").header("Authorization", admin))
                .andExpect(status().isOk()));
    }

    private JsonNode cardDuplicates() throws Exception {
        return overview().get("cardDuplicates");
    }

    private List<JsonNode> open() throws Exception {
        List<JsonNode> result = new ArrayList<>();
        for (JsonNode n : cardDuplicates()) {
            if (n.path("businessId").asLong() == businessId) {
                result.add(n);
            }
        }
        return result;
    }

    private ResultActions resolve(long id, String body) throws Exception {
        return mvc.perform(patch("/api/admin/audit/" + id)
                .header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private JsonNode auditList() throws Exception {
        return read(mvc.perform(get("/api/admin/audit")
                        .param("businessId", String.valueOf(businessId))
                        .header("Authorization", admin))
                .andExpect(status().isOk()));
    }

    private JsonNode auditById(long id) throws Exception {
        for (JsonNode n : auditList()) {
            if (n.path("id").asLong() == id) {
                return n;
            }
        }
        throw new AssertionError("Audit kaydı bulunamadı: " + id);
    }

    private long auditIdByAction(String action) throws Exception {
        for (JsonNode n : auditList()) {
            if (action.equals(n.path("action").asText())) {
                return n.path("id").asLong();
            }
        }
        throw new AssertionError("Audit kaydı bulunamadı: " + action);
    }

    private void stopAndDelete(String slug) throws Exception {
        mvc.perform(patch("/api/admin/businesses/" + businessId)
                        .header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":false}"))
                .andExpect(status().isOk());

        mvc.perform(delete("/api/admin/businesses/" + businessId)
                        .header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmSlug\":\"" + slug + "\"}"))
                .andExpect(status().isNoContent());
    }

    @Test
    void ikinciAbonelik_ozetteGorunur() throws Exception {
        String sub2 = setupDuplicate();

        List<JsonNode> list = open();
        assertThat(list).hasSize(1);
        JsonNode rec = list.get(0);
        assertThat(rec.get("action").asText()).isEqualTo("KART_FAZLA");
        assertThat(rec.get("businessName").asText()).isEqualTo("Kart Abone Kuafor");
        assertThat(rec.get("detail").asText()).contains(sub2);
        assertThat(rec.get("resolvedAt").isNull()).isTrue();
    }

    @Test
    void ertelemeVeDurdurmaGizlemez() throws Exception {
        setupDuplicate();

        mvc.perform(patch("/api/admin/businesses/" + businessId)
                        .header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"followUpOn\":\"2027-12-01\"}"))
                .andExpect(status().isOk());

        mvc.perform(patch("/api/admin/businesses/" + businessId)
                        .header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":false}"))
                .andExpect(status().isOk());

        assertThat(open()).hasSize(1);
    }

    @Test
    void kapatincaKaybolur_geriAlincaDoner() throws Exception {
        setupDuplicate();
        long id = open().get(0).get("id").asLong();

        JsonNode resp = read(resolve(id, "{\"resolved\":true}").andExpect(status().isOk()));
        assertThat(resp.get("resolvedAt").isNull()).isFalse();
        assertThat(resp.get("resolvedBy").asText()).isEqualTo("admin@test.com");
        assertThat(open()).isEmpty();

        JsonNode audit = auditById(id);
        assertThat(audit.get("resolvedAt").isNull()).isFalse();

        resolve(id, "{\"resolved\":false}").andExpect(status().isOk());
        List<JsonNode> again = open();
        assertThat(again).hasSize(1);
        assertThat(again.get(0).get("resolvedAt").isNull()).isTrue();
    }

    @Test
    void isletmeSilinince_kayitKalir() throws Exception {
        String sub2 = setupDuplicate();
        String slug = business().getSlug();

        stopAndDelete(slug);

        List<JsonNode> list = open();
        assertThat(list).hasSize(1);
        JsonNode rec = list.get(0);
        assertThat(rec.get("businessName").asText()).isEqualTo("Kart Abone Kuafor");
        assertThat(rec.get("detail").asText()).contains(sub2);

        resolve(rec.get("id").asLong(), "{\"resolved\":true}").andExpect(status().isOk());
    }

    @Test
    void isletmeFormdanSonraSilinirse_kayitYazilir() throws Exception {
        endsAt(DAY.minusDays(1), false);
        String token = checkout("PRO", "AYLIK");
        String sub = IYZICO.fill(token);
        String slug = business().getSlug();

        // Durdurma da eşitleme başlatır; iyzico kapalıyken silinsin ki sonuç işletme yokken işlensin.
        IYZICO.down = true;
        stopAndDelete(slug);
        IYZICO.down = false;
        sync.syncAll();

        JsonNode found = null;
        for (JsonNode n : cardDuplicates()) {
            boolean noBusiness = n.get("businessId") == null || n.get("businessId").isNull();
            String detail = n.path("detail").asText();
            if (noBusiness && detail.contains(sub) && detail.contains("işletme silinmiş")) {
                found = n;
                break;
            }
        }
        assertThat(found).isNotNull();

        resolve(found.get("id").asLong(), "{\"resolved\":true}").andExpect(status().isOk());
    }

    @Test
    void yetkisizVeGecersiz() throws Exception {
        setupDuplicate();
        long id = open().get(0).get("id").asLong();

        mvc.perform(patch("/api/admin/audit/" + id)
                        .header("Authorization", owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resolved\":true}"))
                .andExpect(status().isForbidden());

        resolve(999999999L, "{\"resolved\":true}").andExpect(status().isNotFound());

        long otherId = auditIdByAction("ISLETME_ACILDI");
        resolve(otherId, "{\"resolved\":true}").andExpect(status().isBadRequest());

        resolve(id, "{}").andExpect(status().isBadRequest());
    }

    @Test
    void ozetNPlus1Yok() throws Exception {
        setupDuplicate();

        SessionFactory sf = emf.unwrap(SessionFactory.class);
        Statistics stats = sf.getStatistics();
        stats.setStatisticsEnabled(true);
        List<Long> added = new ArrayList<>();
        try {
            long before = stats.getPrepareStatementCount();
            overview();
            long first = stats.getPrepareStatementCount() - before;

            for (int i = 0; i < 5; i++) {
                AdminAuditLog log = new AdminAuditLog();
                log.setActor("test");
                log.setBusinessId(businessId);
                log.setBusinessName("Kart Abone Kuafor");
                log.setAction(AdminAuditService.CARD_DUPLICATE);
                log.setDetail("ek " + i);
                log.setCreatedAt(LocalDateTime.now(CLOCK));
                added.add(auditRepo.save(log).getId());
            }

            long before2 = stats.getPrepareStatementCount();
            overview();
            long second = stats.getPrepareStatementCount() - before2;

            assertThat(second).isEqualTo(first);
        } finally {
            stats.setStatisticsEnabled(false);
            if (!added.isEmpty()) {
                auditRepo.deleteAllById(added);
            }
        }
    }
}
