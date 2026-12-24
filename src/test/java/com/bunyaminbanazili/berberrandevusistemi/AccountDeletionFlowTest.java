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

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties",
        properties = "app.email-verification-required=false")
class AccountDeletionFlowTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    private static final String STRONG_PASSWORD = "guclu-sifre-1x7";
    private static final String WRONG_PASSWORD = "yanlis-sifre-9x2";
    private static int phoneCounter = 500000000;

    private String nextPhone() {
        return "05" + (phoneCounter++);
    }

    private JsonNode registerBusiness(String businessName, String ownerName, String email, String phone) throws Exception {
        String body = """
                {
                  "businessName": "%s",
                  "fullName": "%s",
                  "email": "%s",
                  "password": "%s",
                  "phoneNumber": "%s"
                }
                """.formatted(businessName, ownerName, email, STRONG_PASSWORD, phone);
        return json.readTree(mvc.perform(post("/api/auth/register-business")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
    }

    private String login(String email) throws Exception {
        String body = """
                {
                  "email": "%s",
                  "password": "%s"
                }
                """.formatted(email, STRONG_PASSWORD);
        JsonNode resp = json.readTree(mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        return resp.get("accessToken").asText();
    }

    private JsonNode createStaff(String ownerToken, String fullName, String email, String phone, List<Long> serviceIds) throws Exception {
        String body = """
                {
                  "fullName": "%s",
                  "email": "%s",
                  "password": "%s",
                  "phoneNumber": "%s",
                  "title": "Berber",
                  "serviceIds": %s
                }
                """.formatted(fullName, email, STRONG_PASSWORD, phone, json.writeValueAsString(serviceIds));
        return json.readTree(mvc.perform(post("/api/owner/staff")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
    }

    private JsonNode createService(String ownerToken, String name, int price, int duration) throws Exception {
        String body = """
                {
                  "name": "%s",
                  "description": null,
                  "price": %d,
                  "durationMinutes": %d,
                  "sortOrder": 0
                }
                """.formatted(name, price, duration);
        return json.readTree(mvc.perform(post("/api/owner/services")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
    }

    private JsonNode createManualAppointment(String staffToken, Long staffId, List<Long> serviceIds,
                                             LocalDateTime startTime, String customerName, String customerPhone,
                                             int durationMinutes) throws Exception {
        String body = """
                {
                  "staffId": %d,
                  "serviceIds": %s,
                  "startTime": "%s",
                  "customerName": "%s",
                  "customerPhone": "%s",
                  "note": null,
                  "durationMinutes": %d,
                  "totalPrice": null
                }
                """.formatted(staffId, json.writeValueAsString(serviceIds), startTime.toString(), customerName, customerPhone, durationMinutes);
        return json.readTree(mvc.perform(post("/api/panel/appointments")
                        .header("Authorization", "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
    }

    private JsonNode getAppointments(String token, LocalDate from, LocalDate to, Long staffId) throws Exception {
        String url = "/api/panel/appointments?from=" + from + "&to=" + to + (staffId != null ? "&staffId=" + staffId : "");
        return json.readTree(mvc.perform(get(url)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private JsonNode getPublicAppointment(String token) throws Exception {
        return json.readTree(mvc.perform(get("/api/public/appointments/" + token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private void deleteAccount(String token, String password, int expectedStatus) throws Exception {
        String body = """
                {
                  "password": "%s"
                }
                """.formatted(password);
        mvc.perform(post("/api/panel/me/delete-account")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().is(expectedStatus));
    }

    @Test
    void calisanKendiHesabiniYanlisSifreyleSilemezVeHalaGirisYapabilir() throws Exception {
        // İşletme A kaydı
        String emailA = "ownerA-" + System.nanoTime() + "@test.com";
        String phoneA = nextPhone();
        JsonNode regA = registerBusiness("İşletme A", "Sahip A", emailA, phoneA);
        String ownerTokenA = regA.get("accessToken").asText();
        Long businessIdA = regA.get("businessId").asLong();
        String businessSlugA = regA.get("businessSlug").asText();

        // Hizmet oluştur
        JsonNode service = createService(ownerTokenA, "Saç Kesimi", 300, 30);
        Long serviceId = service.get("id").asLong();

        // Çalışan ekle
        String staffEmail = "staffA-" + System.nanoTime() + "@test.com";
        String staffPhone = nextPhone();
        JsonNode staffResp = createStaff(ownerTokenA, "Çalışan A", staffEmail, staffPhone, List.of(serviceId));
        Long staffId = staffResp.get("id").asLong();

        // Çalışan giriş yap
        String staffToken = login(staffEmail);

        // Yanlış şifreyle silme denemesi -> 400
        deleteAccount(staffToken, WRONG_PASSWORD, 400);

        // Hala giriş yapabilmeli
        String newToken = login(staffEmail);
        assertThat(newToken).isNotBlank();

        // Profil hala erişilebilir
        JsonNode me = json.readTree(mvc.perform(get("/api/panel/me")
                        .header("Authorization", "Bearer " + newToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(me.get("fullName").asText()).isEqualTo("Çalışan A");
        assertThat(me.get("email").asText()).isEqualTo(staffEmail.toLowerCase(java.util.Locale.ROOT)); // e-posta küçük harfe çevrilerek saklanır
    }

    @Test
    void calisanDogruSifreyleSilinceGirisYapamazIsletmeVeSahipDururGecmisRandevularKalir() throws Exception {
        // İşletme B kaydı
        String emailB = "ownerB-" + System.nanoTime() + "@test.com";
        String phoneB = nextPhone();
        JsonNode regB = registerBusiness("İşletme B", "Sahip B", emailB, phoneB);
        String ownerTokenB = regB.get("accessToken").asText();
        Long businessIdB = regB.get("businessId").asLong();
        String businessSlugB = regB.get("businessSlug").asText();

        // Hizmet oluştur
        JsonNode service = createService(ownerTokenB, "Saç Kesimi", 300, 30);
        Long serviceId = service.get("id").asLong();

        // Çalışan ekle
        String staffEmail = "staffB-" + System.nanoTime() + "@test.com";
        String staffPhone = nextPhone();
        JsonNode staffResp = createStaff(ownerTokenB, "Çalışan B", staffEmail, staffPhone, List.of(serviceId));
        Long staffId = staffResp.get("id").asLong();

        // Çalışan giriş yap
        String staffToken = login(staffEmail);

        // Geçmiş randevu oluştur (dün, COMPLETED)
        LocalDateTime past = LocalDate.now().minusDays(1).atTime(10, 0);
        JsonNode apptResp = createManualAppointment(staffToken, staffId, List.of(serviceId), past, "Müşteri X", "05321112233", 30);
        Long appointmentId = apptResp.get("id").asLong();
        // Bitiş saati geçmiş elle randevu doğrudan COMPLETED oluşur (AppointmentService.createManual)
        assertThat(apptResp.get("status").asText()).isEqualTo("COMPLETED");

        // Çalışanı doğru şifreyle sil
        deleteAccount(staffToken, STRONG_PASSWORD, 204);

        // Çalışan artık giriş yapamaz (401)
        mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + staffEmail + "\",\"password\":\"" + STRONG_PASSWORD + "\"}"))
                .andExpect(status().isUnauthorized());

        // İşletme ve sahip hala duruyor - sahip giriş yapabilir
        String ownerTokenStill = login(emailB);
        assertThat(ownerTokenStill).isNotBlank();

        // İşletme sayfası hala yayında
        JsonNode publicBiz = json.readTree(mvc.perform(get("/api/public/businesses/" + businessSlugB))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(publicBiz.get("name").asText()).isEqualTo("İşletme B");

        // Sahibin randevu listesinde geçmiş randevu görünür, müşteri adı durur, berber adı "Eski personel" olur
        JsonNode appointments = getAppointments(ownerTokenStill, LocalDate.now().minusDays(2), LocalDate.now(), null);
        assertThat(appointments.isArray()).isTrue();
        boolean found = false;
        for (JsonNode a : appointments) {
            if (a.get("id").asLong() == appointmentId) {
                found = true;
                assertThat(a.get("customerName").asText()).isEqualTo("Müşteri X");
                assertThat(a.get("staffName").asText()).isEqualTo("Eski personel");
                assertThat(a.get("status").asText()).isEqualTo("COMPLETED");
                break;
            }
        }
        assertThat(found).as("Silinen çalışanın geçmiş randevusu sahibin listesinde bulunmalı").isTrue();

    }

    @Test
    void sahipIsletmeHesabiniSilinceHerkeseAcikSayfa404SahipVeCalisanGirisYapamaz() throws Exception {
        // İşletme C kaydı
        String emailC = "ownerC-" + System.nanoTime() + "@test.com";
        String phoneC = nextPhone();
        JsonNode regC = registerBusiness("İşletme C", "Sahip C", emailC, phoneC);
        String ownerTokenC = regC.get("accessToken").asText();
        Long businessIdC = regC.get("businessId").asLong();
        String businessSlugC = regC.get("businessSlug").asText();

        // Hizmet oluştur
        JsonNode service = createService(ownerTokenC, "Saç Kesimi", 300, 30);
        Long serviceId = service.get("id").asLong();

        // Çalışan ekle
        String staffEmail = "staffC-" + System.nanoTime() + "@test.com";
        String staffPhone = nextPhone();
        JsonNode staffResp = createStaff(ownerTokenC, "Çalışan C", staffEmail, staffPhone, List.of(serviceId));
        Long staffId = staffResp.get("id").asLong();

        // Çalışan giriş yap
        String staffToken = login(staffEmail);

        // Sahip hesabını sil (sahip de /api/panel/me/delete-account kullanır)
        deleteAccount(ownerTokenC, STRONG_PASSWORD, 204);

        // İşletme herkese açık sayfası 404
        mvc.perform(get("/api/public/businesses/" + businessSlugC))
                .andExpect(status().isNotFound());

        // Sahip giriş yapamaz
        mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + emailC + "\",\"password\":\"" + STRONG_PASSWORD + "\"}"))
                .andExpect(status().isUnauthorized());

        // Çalışan giriş yapamaz
        mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + staffEmail + "\",\"password\":\"" + STRONG_PASSWORD + "\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void baskaBirIsletmeBuSilmelerdenEtkilenmez() throws Exception {
        // İşletme D (silinecek)
        String emailD = "ownerD-" + System.nanoTime() + "@test.com";
        String phoneD = nextPhone();
        JsonNode regD = registerBusiness("İşletme D", "Sahip D", emailD, phoneD);
        String ownerTokenD = regD.get("accessToken").asText();
        String businessSlugD = regD.get("businessSlug").asText();

        // Hizmet oluştur
        JsonNode serviceD = createService(ownerTokenD, "Saç Kesimi", 300, 30);
        Long serviceIdD = serviceD.get("id").asLong();

        // Çalışan ekle
        String staffEmailD = "staffD-" + System.nanoTime() + "@test.com";
        String staffPhoneD = nextPhone();
        createStaff(ownerTokenD, "Çalışan D", staffEmailD, staffPhoneD, List.of(serviceIdD));

        // İşletme E (bağımsız, etkilenmemeli)
        String emailE = "ownerE-" + System.nanoTime() + "@test.com";
        String phoneE = nextPhone();
        JsonNode regE = registerBusiness("İşletme E", "Sahip E", emailE, phoneE);
        String ownerTokenE = regE.get("accessToken").asText();
        String businessSlugE = regE.get("businessSlug").asText();

        // Hizmet oluştur
        JsonNode serviceE = createService(ownerTokenE, "Sakal Tıraşı", 200, 20);
        Long serviceIdE = serviceE.get("id").asLong();

        // Çalışan ekle
        String staffEmailE = "staffE-" + System.nanoTime() + "@test.com";
        String staffPhoneE = nextPhone();
        JsonNode staffRespE = createStaff(ownerTokenE, "Çalışan E", staffEmailE, staffPhoneE, List.of(serviceIdE));
        Long staffIdE = staffRespE.get("id").asLong();

        // Çalışan E giriş yap
        String staffTokenE = login(staffEmailE);

        // Randevu oluştur (gelecek)
        LocalDateTime future = LocalDate.now().plusDays(2).atTime(14, 0);
        JsonNode apptE = createManualAppointment(staffTokenE, staffIdE, List.of(serviceIdE), future, "Müşteri Y", "05324445566", 30);
        Long appointmentIdE = apptE.get("id").asLong();

        // İşletme D'yi sil (sahip D siler)
        deleteAccount(ownerTokenD, STRONG_PASSWORD, 204);

        // İşletme E etkilenmemeli: sahip E giriş yapabilir
        String ownerTokenEAfter = login(emailE);
        assertThat(ownerTokenEAfter).isNotBlank();

        // İşletme E sayfası yayında
        JsonNode publicBizE = json.readTree(mvc.perform(get("/api/public/businesses/" + businessSlugE))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(publicBizE.get("name").asText()).isEqualTo("İşletme E");

        // Çalışan E giriş yapabilir
        String staffTokenEAfter = login(staffEmailE);
        assertThat(staffTokenEAfter).isNotBlank();

        // Hizmetler duruyor
        JsonNode servicesE = json.readTree(mvc.perform(get("/api/owner/services")
                        .header("Authorization", "Bearer " + ownerTokenEAfter))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(servicesE.isArray()).isTrue();
        assertThat(servicesE.size()).isGreaterThan(0);

        // Randevular duruyor
        JsonNode appointmentsE = getAppointments(ownerTokenEAfter, LocalDate.now(), LocalDate.now().plusDays(5), null);
        boolean foundE = false;
        for (JsonNode a : appointmentsE) {
            if (a.get("id").asLong() == appointmentIdE) {
                foundE = true;
                assertThat(a.get("customerName").asText()).isEqualTo("Müşteri Y");
                assertThat(a.get("status").asText()).isEqualTo("CONFIRMED");
                break;
            }
        }
        assertThat(foundE).as("İşletme E'nin randevusu silinmemeli").isTrue();
    }

    @Test
    void silinenIsletmeninMusteriRandevuLinkiIsletmeBilgisiSizdirmaz() throws Exception {
        // İşletme F kaydı
        String emailF = "ownerF-" + System.nanoTime() + "@test.com";
        String phoneF = nextPhone();
        JsonNode regF = registerBusiness("İşletme F", "Sahip F", emailF, phoneF);
        String ownerTokenF = regF.get("accessToken").asText();
        String businessSlugF = regF.get("businessSlug").asText();

        // Hizmet oluştur
        JsonNode service = createService(ownerTokenF, "Saç Kesimi", 300, 30);
        Long serviceId = service.get("id").asLong();

        // Çalışan ekle
        String staffEmail = "staffF-" + System.nanoTime() + "@test.com";
        String staffPhone = nextPhone();
        JsonNode staffResp = createStaff(ownerTokenF, "Çalışan F", staffEmail, staffPhone, List.of(serviceId));
        Long staffId = staffResp.get("id").asLong();

        // Çalışan giriş yap
        String staffToken = login(staffEmail);

        // Gelecek randevu oluştur (müşteri linki test edilecek)
        // Yeni işletme pazar kapalı: hedef gün pazara denk gelirse pazartesiye kaydır (test haftanın gününe bağlı kalmasın)
        LocalDateTime future = (LocalDate.now().plusDays(3).getDayOfWeek() == java.time.DayOfWeek.SUNDAY ? LocalDate.now().plusDays(4) : LocalDate.now().plusDays(3)).atTime(11, 0);
        String bookingBody = "{\"staffId\":" + staffId + ",\"serviceIds\":[" + serviceId + "],\"startTime\":\""
                + future + "\",\"customerName\":\"Müşteri Z\",\"customerPhone\":\"05327778899\",\"note\":null}";
        JsonNode booking = json.readTree(mvc.perform(post("/api/public/businesses/" + businessSlugF + "/appointments")
                        .contentType(MediaType.APPLICATION_JSON).content(bookingBody))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        String manageToken = booking.get("manageToken").asText();
        // Silmeden önce link çalışıyor
        getPublicAppointment(manageToken);

        // İşletmeyi sil (sahip siler)
        deleteAccount(ownerTokenF, STRONG_PASSWORD, 204);

        // AccountDeletionService.deleteBusiness randevuları da sildiği için
        // müşteri linki 404 dönmeli (veya anonimleştirilmiş veri - ama servis siler)
        mvc.perform(get("/api/public/appointments/" + manageToken))
                .andExpect(status().isNotFound());

        // Ek doğrulama: işletme sayfası da 404
        mvc.perform(get("/api/public/businesses/" + businessSlugF))
                .andExpect(status().isNotFound());
    }
}
