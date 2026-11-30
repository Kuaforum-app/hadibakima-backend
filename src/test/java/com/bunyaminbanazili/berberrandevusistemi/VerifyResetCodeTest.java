package com.bunyaminbanazili.berberrandevusistemi;

import com.bunyaminbanazili.berberrandevusistemi.account.MailMessage;
import com.bunyaminbanazili.berberrandevusistemi.account.Mailer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Şifremi unuttum iki adım: önce kod kontrol edilir (harcanmaz), sonra yeni şifre aynı kodla belirlenir. */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application.properties",
        properties = {"app.email-verification-required=false"})
class VerifyResetCodeTest {

    static class RecordingMailer implements Mailer {
        final List<MailMessage> sent = new CopyOnWriteArrayList<>();

        @Override
        public void send(MailMessage message) {
            sent.add(message);
        }
    }

    @TestConfiguration
    static class TestMail {
        @Bean
        @Primary
        RecordingMailer verifyResetRecordingMailer() {
            return new RecordingMailer();
        }
    }

    @Autowired
    MockMvc mvc;
    @Autowired
    RecordingMailer mails;

    private ResultActions postJson(String url, String body) throws Exception {
        return mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String register() throws Exception {
        String email = "sifirla" + System.nanoTime() + "@test.com";
        postJson("/api/auth/register-business", "{\"businessName\":\"Kod Salon\",\"fullName\":\"Kod Sahibi\",\"email\":\""
                + email + "\",\"password\":\"guclu-sifre-1x7\",\"phoneNumber\":\"05391112255\"}")
                .andExpect(status().isCreated());
        return email;
    }

    private String resetCode(String email) throws Exception {
        postJson("/api/auth/forgot-password", "{\"email\":\"" + email + "\"}").andExpect(status().isNoContent());
        for (int i = 0; i < 50; i++) {
            for (MailMessage m : mails.sent) {
                if (m.to().equalsIgnoreCase(email) && m.subject().contains("sıfırlama")) {
                    Matcher x = Pattern.compile("\\b(\\d{6})\\b").matcher(m.body());
                    if (x.find()) return x.group(1);
                }
            }
            Thread.sleep(100);
        }
        throw new AssertionError("Sıfırlama e-postası gelmedi: " + email);
    }

    private ResultActions verify(String email, String code) throws Exception {
        return postJson("/api/auth/verify-reset-code", "{\"email\":\"" + email + "\",\"code\":\"" + code + "\"}");
    }

    private ResultActions reset(String email, String code) throws Exception {
        return postJson("/api/auth/reset-password",
                "{\"email\":\"" + email + "\",\"code\":\"" + code + "\",\"newPassword\":\"yeni-sifre-9q4w\"}");
    }

    private static String wrong(String code) {
        return code.equals("000000") ? "111111" : "000000";
    }

    @Test
    void dogruKodKontroldenGecerHarcanmazSonraSifreBelirlenir() throws Exception {
        String email = register();
        String code = resetCode(email);

        verify(email, wrong(code)).andExpect(status().isBadRequest());
        verify(email, code).andExpect(status().isNoContent());
        verify(email, code).andExpect(status().isNoContent()); // kontrol kodu harcamaz
        reset(email, code).andExpect(status().isNoContent());
        verify(email, code).andExpect(status().isBadRequest()); // şifre belirlenince kod kullanıldı
        postJson("/api/auth/login", "{\"email\":\"" + email + "\",\"password\":\"yeni-sifre-9q4w\"}")
                .andExpect(status().isOk());
    }

    @Test
    void besYanlisKontroldeKodYanar() throws Exception {
        String email = register();
        String code = resetCode(email);
        for (int i = 0; i < 5; i++) verify(email, wrong(code)).andExpect(status().isBadRequest());
        verify(email, code).andExpect(status().isBadRequest());
        reset(email, code).andExpect(status().isBadRequest());
    }

    @Test
    void kayitsizEpostaAyniHatayiAlir() throws Exception {
        verify("yok" + System.nanoTime() + "@test.com", "123456").andExpect(status().isBadRequest());
    }
}
