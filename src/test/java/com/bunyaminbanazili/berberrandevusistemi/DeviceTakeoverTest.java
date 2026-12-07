package com.bunyaminbanazili.berberrandevusistemi;

import com.bunyaminbanazili.berberrandevusistemi.entity.DeviceToken;
import com.bunyaminbanazili.berberrandevusistemi.repository.DeviceTokenRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Cihaz jetonu ele geçirme koruması: aynı installationId ile taşınabilir.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties",
        properties = {"app.email-verification-required=false"})
class DeviceTakeoverTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;
    @Autowired
    DeviceTokenRepository deviceTokenRepository;

    private String registerBusiness(String email, String phone) throws Exception {
        String body = "{\"businessName\":\"Test Salon\",\"fullName\":\"Test Sahibi\",\"email\":\"" + email
                + "\",\"password\":\"guclu-sifre-1x7\",\"phoneNumber\":\"" + phone + "\"}";
        mvc.perform(post("/api/auth/register-business").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
        return login(email).get("accessToken").asText();
    }

    private JsonNode login(String email) throws Exception {
        return json.readTree(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"guclu-sifre-1x7\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private void reg(String access, String token, String installationId) throws Exception {
        String body;
        if (installationId == null) {
            body = "{\"token\":\"" + token + "\",\"platform\":\"android\"}";
        } else {
            body = "{\"token\":\"" + token + "\",\"platform\":\"android\",\"installationId\":\"" + installationId + "\"}";
        }
        mvc.perform(post("/api/panel/devices")
                        .header("Authorization", "Bearer " + access)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isNoContent());
    }

    private Long sahip(String token) {
        return deviceTokenRepository.findByToken(token).orElseThrow().getStaff().getId();
    }

    private String uniqueToken() {
        return "ExponentPushToken[" + System.nanoTime() + "]";
    }

    @Test
    void aKaydederBBaskaInstileTasinamaz() throws Exception {
        String accessA = registerBusiness("a" + System.nanoTime() + "@test.com", "05391112277");
        String accessB = registerBusiness("b" + System.nanoTime() + "@test.com", "05391112288");
        String token = uniqueToken();

        reg(accessA, token, "inst-1");
        reg(accessB, token, "inst-2");

        assertThat(sahip(token)).isEqualTo(getStaffId(accessA));
    }

    @Test
    void aKaydederBBInstallationIdYokTasinamaz() throws Exception {
        String accessA = registerBusiness("a" + System.nanoTime() + "@test.com", "05391112277");
        String accessB = registerBusiness("b" + System.nanoTime() + "@test.com", "05391112288");
        String token = uniqueToken();

        reg(accessA, token, "inst-1");
        reg(accessB, token, null);

        assertThat(sahip(token)).isEqualTo(getStaffId(accessA));
    }

    @Test
    void aKaydederBAyniInstileTasinir() throws Exception {
        String accessA = registerBusiness("a" + System.nanoTime() + "@test.com", "05391112277");
        String accessB = registerBusiness("b" + System.nanoTime() + "@test.com", "05391112288");
        String token = uniqueToken();

        reg(accessA, token, "inst-1");
        reg(accessB, token, "inst-1");

        assertThat(sahip(token)).isEqualTo(getStaffId(accessB));
    }

    @Test
    void eskiKayitInstallationIdYokBaskaInstileTasinmaz() throws Exception {
        String accessA = registerBusiness("a" + System.nanoTime() + "@test.com", "05391112277");
        String accessB = registerBusiness("b" + System.nanoTime() + "@test.com", "05391112288");
        String token = uniqueToken();

        reg(accessA, token, null);
        reg(accessB, token, "inst-3");

        assertThat(sahip(token)).isEqualTo(getStaffId(accessA));
        DeviceToken dt = deviceTokenRepository.findByToken(token).orElseThrow();
        assertThat(dt.getInstallationId()).isNull();
    }

    @Test
    void aKaydederInstallationIdsizBBInstallationIleTasinmaz() throws Exception {
        String accessA = registerBusiness("a" + System.nanoTime() + "@test.com", "05391112277");
        String accessB = registerBusiness("b" + System.nanoTime() + "@test.com", "05391112288");
        String token = uniqueToken();

        reg(accessA, token, null);
        reg(accessB, token, "inst-5");

        assertThat(sahip(token)).isEqualTo(getStaffId(accessA));
        DeviceToken dt = deviceTokenRepository.findByToken(token).orElseThrow();
        assertThat(dt.getInstallationId()).isNull();
    }

    @Test
    void aOnceInstallationIdsizSonraInstileGunceller() throws Exception {
        String accessA = registerBusiness("a" + System.nanoTime() + "@test.com", "05391112277");
        String token = uniqueToken();

        reg(accessA, token, null);
        reg(accessA, token, "inst-9");

        assertThat(sahip(token)).isEqualTo(getStaffId(accessA));
        DeviceToken dt = deviceTokenRepository.findByToken(token).orElseThrow();
        assertThat(dt.getInstallationId()).isEqualTo("inst-9");
    }

    @Test
    void installationId65Karakter400Doner() throws Exception {
        String accessA = registerBusiness("a" + System.nanoTime() + "@test.com", "05391112277");
        String token = uniqueToken();
        String longInst = "x".repeat(65);

        String body = "{\"token\":\"" + token + "\",\"platform\":\"android\",\"installationId\":\"" + longInst + "\"}";
        mvc.perform(post("/api/panel/devices")
                        .header("Authorization", "Bearer " + accessA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
    }

    private Long getStaffId(String accessToken) throws Exception {
        String meBody = mvc.perform(get("/api/panel/me")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(meBody).get("id").asLong();
    }
}
