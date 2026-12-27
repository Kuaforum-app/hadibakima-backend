package com.bunyaminbanazili.berberrandevusistemi.billing;

import com.bunyaminbanazili.berberrandevusistemi.entity.Business;
import com.bunyaminbanazili.berberrandevusistemi.enums.SubscriptionPlan;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CardPlanLockTest extends CardSubscriptionTestBase {

    @Test
    void proSurerkenBaslangicAlinamaz() throws Exception {
        endsAt(DAY.plusDays(20), false);
        checkoutRaw(form("BASLANGIC", "AYLIK")).andExpect(status().isBadRequest());
        assertTrue(cards.findByBusinessIdOrderByIdDesc(businessId).isEmpty());
        checkoutRaw(form("PRO", "YILLIK")).andExpect(status().isOk());
    }

    @Test
    void denemedeBaslangicAlinabilir() throws Exception {
        endsAt(DAY.plusDays(20), true);
        JsonNode s = state();
        assertEquals("PRO", s.get("currentPlan").asText());
        assertTrue(s.get("trial").asBoolean());
        checkoutRaw(form("BASLANGIC", "AYLIK")).andExpect(status().isOk());
    }

    @Test
    void suresiBitmisBaslangicAlinabilir() throws Exception {
        endsAt(DAY.minusDays(1), false);
        checkoutRaw(form("BASLANGIC", "AYLIK")).andExpect(status().isOk());
    }

    @Test
    void baslangicPaketliIsletmeBaslangicAlabilir() throws Exception {
        Business b = business();
        b.setPlan(SubscriptionPlan.BASLANGIC);
        businesses.save(b);
        endsAt(DAY.plusDays(20), false);
        JsonNode s = state();
        assertEquals("BASLANGIC", s.get("currentPlan").asText());
        checkoutRaw(form("BASLANGIC", "AYLIK")).andExpect(status().isOk());
    }
}
