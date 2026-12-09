package com.bunyaminbanazili.berberrandevusistemi;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.bunyaminbanazili.berberrandevusistemi.entity.Staff;
import com.bunyaminbanazili.berberrandevusistemi.repository.StaffRepository;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Personel ünvan (title) doğrulama testleri.
 * StaffTitles.ALLOWED listesi, büyük/küçük harf duyarsız eşleşme, kanonik yazım,
 * boş string -> null, "İşletme sahibi" yalnızca sahibe, listede olmayan eski ünvan aynen gelirse değişmez.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties",
        properties = "app.email-verification-required=false")
class StaffTitleTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Autowired
    StaffRepository staffRepository;

    private String ownerToken;
    private Long businessId;

    @BeforeEach
    void setup() throws Exception {
        String uniqueEmail = "owner-" + System.nanoTime() + "@test.com";
        String registerBody = "{\"businessName\":\"Test İşletme\",\"fullName\":\"Sahip Adı\","
                + "\"email\":\"" + uniqueEmail + "\",\"password\":\"guclu-sifre-1x7\",\"phoneNumber\":\"05391112233\"}";
        JsonNode reg = json.readTree(mvc.perform(post("/api/auth/register-business")
                        .contentType(MediaType.APPLICATION_JSON).content(registerBody))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());

        ownerToken = reg.get("accessToken").asText();
        businessId = reg.get("businessId").asLong();
    }

    private ResultActions putMe(String token, Map<String, Object> body) throws Exception {
        return mvc.perform(put("/api/panel/me")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)));
    }

    private JsonNode getMe(String token) throws Exception {
        return json.readTree(mvc.perform(get("/api/panel/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private ResultActions createStaff(String token, Map<String, Object> body) throws Exception {
        return mvc.perform(post("/api/owner/staff")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)));
    }

    private ResultActions updateStaff(String token, Long staffId, Map<String, Object> body) throws Exception {
        return mvc.perform(put("/api/owner/staff/" + staffId)
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)));
    }

    private JsonNode getStaff(String token, Long staffId) throws Exception {
        JsonNode list = json.readTree(mvc.perform(get("/api/owner/staff")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        for (JsonNode n : list) {
            if (n.get("id").asLong() == staffId) return n;
        }
        throw new AssertionError("Personel listede yok: " + staffId);
    }

    private Long createStaffAndReturnId(String title) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("fullName", "Personel Adı");
        body.put("email", "staff-" + System.nanoTime() + "@test.com");
        body.put("password", "guclu-sifre-1x7");
        body.put("phoneNumber", "05391112244");
        body.put("title", title);
        body.put("serviceIds", new java.util.ArrayList<Long>());

        JsonNode resp = json.readTree(createStaff(ownerToken, body)
                .andExpect(status().is2xxSuccessful())
                .andReturn().getResponse().getContentAsString());
        return resp.get("id").asLong();
    }

    @Test
    void sahipPutMe_titleUstaKucukHarf_200VeKanonikYazim() throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("title", "usta");

        putMe(ownerToken, body).andExpect(status().isOk());

        JsonNode me = getMe(ownerToken);
        assertThat(me.get("title").asText()).isEqualTo("Usta");
    }

    @Test
    void sahipPutMe_titleIsletmeSahibi_200() throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("title", "İşletme sahibi");

        putMe(ownerToken, body).andExpect(status().isOk());

        JsonNode me = getMe(ownerToken);
        assertThat(me.get("title").asText()).isEqualTo("İşletme sahibi");
    }

    @Test
    void sahipPostStaff_titleIsletmeSahibi_400_titleKalfa_2xx() throws Exception {
        // "İşletme sahibi" personele verilemez -> 400
        Map<String, Object> bodyOwner = new HashMap<>();
        bodyOwner.put("fullName", "Personel Adı");
        bodyOwner.put("email", "staff-" + System.nanoTime() + "@test.com");
        bodyOwner.put("password", "guclu-sifre-1x7");
        bodyOwner.put("phoneNumber", "05391112244");
        bodyOwner.put("title", "İşletme sahibi");
        bodyOwner.put("serviceIds", new java.util.ArrayList<Long>());

        createStaff(ownerToken, bodyOwner).andExpect(status().isBadRequest());

        // Geçerli ünvan "Kalfa" -> 2xx
        Map<String, Object> bodyValid = new HashMap<>();
        bodyValid.put("fullName", "Personel Adı 2");
        bodyValid.put("email", "staff-" + System.nanoTime() + "@test.com");
        bodyValid.put("password", "guclu-sifre-1x7");
        bodyValid.put("phoneNumber", "05391112244");
        bodyValid.put("title", "Kalfa");
        bodyValid.put("serviceIds", new java.util.ArrayList<Long>());

        createStaff(ownerToken, bodyValid).andExpect(status().is2xxSuccessful());
    }

    @Test
    void sahipPutStaff_titlePatron_400_titleBos_200VeNull() throws Exception {
        Long staffId = createStaffAndReturnId("Usta");

        // Listede olmayan "Patron" -> 400
        Map<String, Object> bodyInvalid = new HashMap<>();
        bodyInvalid.put("title", "Patron");
        updateStaff(ownerToken, staffId, bodyInvalid).andExpect(status().isBadRequest());

        // Boş string -> 200 ve title null
        Map<String, Object> bodyEmpty = new HashMap<>();
        bodyEmpty.put("title", "");
        updateStaff(ownerToken, staffId, bodyEmpty).andExpect(status().isOk());

        JsonNode staff = getStaff(ownerToken, staffId);
        assertThat(staff.get("title").isNull()).isTrue();
    }

    @Test
    void eskiUnvanListedeYoksaAynenGonderilirse_200VeDegismez() throws Exception {
        Long staffId = createStaffAndReturnId("Usta");

        // Repository ile personelin unvanını listede olmayan bir değere çek
        Staff staff = staffRepository.findById(staffId).orElseThrow();
        staff.setTitle("Usta Berber");
        staffRepository.save(staff);

        // Sahip aynı eski unvanı gönderirse 200 ve unvan değişmez
        Map<String, Object> body = new HashMap<>();
        body.put("title", "Usta Berber");
        updateStaff(ownerToken, staffId, body).andExpect(status().isOk());

        JsonNode updated = getStaff(ownerToken, staffId);
        assertThat(updated.get("title").asText()).isEqualTo("Usta Berber");
    }
}
