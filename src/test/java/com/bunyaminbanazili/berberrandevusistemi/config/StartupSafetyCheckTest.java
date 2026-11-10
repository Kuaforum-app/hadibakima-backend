package com.bunyaminbanazili.berberrandevusistemi.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class StartupSafetyCheckTest {

    /** 54 byte'lık düz metnin base64'ü: 32 byte eşiğini rahatça geçer. */
    private static final String VALID_JWT_SECRET =
            "c2VjdXJlLXNlY3JldC1rZXktZm9yLXRlc3RpbmctcHVycG9zZXMtb25seS0xMjM0NTY3ODkw";
    private static final String VALID_MAIL_HOST = "smtp.example.com";
    private static final String VALID_BASE_URL = "https://example.com";

    private AppProperties props;
    private Environment env;

    @BeforeEach
    void setUp() {
        props = mock(AppProperties.class);
        env = mock(Environment.class);
        when(props.seedDemo()).thenReturn(false);
        when(props.adminEnabled()).thenReturn(false);
        when(props.publicBaseUrl()).thenReturn(VALID_BASE_URL);
        when(props.smsEnabled()).thenReturn(false);
    }

    private void prodProfil() {
        when(env.acceptsProfiles(any(Profiles.class))).thenReturn(false);
    }

    private void devProfil() {
        when(env.acceptsProfiles(any(Profiles.class))).thenReturn(true);
    }

    private StartupSafetyCheck create(String jwtSecret, String mailHost) {
        return new StartupSafetyCheck(props, env, jwtSecret, mailHost, true);
    }

    // ---- JWT_SECRET ----

    @Test
    void prodProfilindeGelistirmeJwtAnahtariylaAcilistaIstisnaFirlatir() {
        prodProfil();
        StartupSafetyCheck check = create(StartupSafetyCheck.DEV_JWT_SECRET, VALID_MAIL_HOST);
        assertThatThrownBy(check::check).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void prodProfilindeKisaJwtAnahtariylaAcilistaIstisnaFirlatir() {
        prodProfil();
        // "short" -> 5 byte, 32 byte esiginin altinda
        StartupSafetyCheck check = create("c2hvcnQ=", VALID_MAIL_HOST);
        assertThatThrownBy(check::check).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void prodProfilindeGecerliJwtAnahtariylaAcilistaIstisnaFirlatmaz() {
        prodProfil();
        StartupSafetyCheck check = create(VALID_JWT_SECRET, VALID_MAIL_HOST);
        assertThatCode(check::check).doesNotThrowAnyException();
    }

    @Test
    void devProfilindeGelistirmeJwtAnahtariylaAcilistaIstisnaFirlatmaz() {
        devProfil();
        StartupSafetyCheck check = create(StartupSafetyCheck.DEV_JWT_SECRET, VALID_MAIL_HOST);
        assertThatCode(check::check).doesNotThrowAnyException();
    }

    // ---- SEED_DEMO ----

    @Test
    void prodProfilindeSeedDemoAcikkenAcilistaIstisnaFirlatir() {
        prodProfil();
        when(props.seedDemo()).thenReturn(true);
        StartupSafetyCheck check = create(VALID_JWT_SECRET, VALID_MAIL_HOST);
        assertThatThrownBy(check::check).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void prodProfilindeSeedDemoKapaliykenAcilistaIstisnaFirlatmaz() {
        prodProfil();
        when(props.seedDemo()).thenReturn(false);
        StartupSafetyCheck check = create(VALID_JWT_SECRET, VALID_MAIL_HOST);
        assertThatCode(check::check).doesNotThrowAnyException();
    }

    @Test
    void devProfilindeSeedDemoAcikkenAcilistaIstisnaFirlatmaz() {
        devProfil();
        when(props.seedDemo()).thenReturn(true);
        StartupSafetyCheck check = create(VALID_JWT_SECRET, VALID_MAIL_HOST);
        assertThatCode(check::check).doesNotThrowAnyException();
    }

    // ---- ADMIN_PASSWORD ----

    @Test
    void prodProfilindeVarsayilanAdminSifresiyleAcilistaIstisnaFirlatir() {
        prodProfil();
        when(props.adminEnabled()).thenReturn(true);
        AppProperties.Admin admin = mock(AppProperties.Admin.class);
        when(admin.password()).thenReturn(StartupSafetyCheck.DEV_ADMIN_PASSWORD);
        when(props.admin()).thenReturn(admin);
        StartupSafetyCheck check = create(VALID_JWT_SECRET, VALID_MAIL_HOST);
        assertThatThrownBy(check::check).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void prodProfilindeKisaAdminSifresiyleAcilistaIstisnaFirlatir() {
        prodProfil();
        when(props.adminEnabled()).thenReturn(true);
        AppProperties.Admin admin = mock(AppProperties.Admin.class);
        when(admin.password()).thenReturn("kisa");
        when(props.admin()).thenReturn(admin);
        StartupSafetyCheck check = create(VALID_JWT_SECRET, VALID_MAIL_HOST);
        assertThatThrownBy(check::check).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void prodProfilindeGecerliAdminSifresiyleAcilistaIstisnaFirlatmaz() {
        prodProfil();
        when(props.adminEnabled()).thenReturn(true);
        AppProperties.Admin admin = mock(AppProperties.Admin.class);
        when(admin.password()).thenReturn("gucluSifre123456");
        when(props.admin()).thenReturn(admin);
        StartupSafetyCheck check = create(VALID_JWT_SECRET, VALID_MAIL_HOST);
        assertThatCode(check::check).doesNotThrowAnyException();
    }

    @Test
    void devProfilindeVarsayilanAdminSifresiyleAcilistaIstisnaFirlatmaz() {
        devProfil();
        when(props.adminEnabled()).thenReturn(true);
        AppProperties.Admin admin = mock(AppProperties.Admin.class);
        when(admin.password()).thenReturn(StartupSafetyCheck.DEV_ADMIN_PASSWORD);
        when(props.admin()).thenReturn(admin);
        StartupSafetyCheck check = create(VALID_JWT_SECRET, VALID_MAIL_HOST);
        assertThatCode(check::check).doesNotThrowAnyException();
    }

    // ---- MAIL_HOST ----

    @Test
    void prodProfilindeMailHostBosIkenAcilistaIstisnaFirlatir() {
        prodProfil();
        StartupSafetyCheck check = create(VALID_JWT_SECRET, "");
        assertThatThrownBy(check::check).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void prodProfilindeMailHostNullIkenAcilistaIstisnaFirlatir() {
        prodProfil();
        StartupSafetyCheck check = create(VALID_JWT_SECRET, null);
        assertThatThrownBy(check::check).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void prodProfilindeMailHostDoluIkenAcilistaIstisnaFirlatmaz() {
        prodProfil();
        StartupSafetyCheck check = create(VALID_JWT_SECRET, VALID_MAIL_HOST);
        assertThatCode(check::check).doesNotThrowAnyException();
    }

    @Test
    void devProfilindeMailHostBosIkenAcilistaIstisnaFirlatmaz() {
        devProfil();
        StartupSafetyCheck check = create(VALID_JWT_SECRET, "");
        assertThatCode(check::check).doesNotThrowAnyException();
    }

    // ---- PUBLIC_BASE_URL ----

    @Test
    void prodProfilindePublicBaseUrlHttpsDegilseAcilistaIstisnaFirlatir() {
        prodProfil();
        when(props.publicBaseUrl()).thenReturn("http://example.com");
        StartupSafetyCheck check = create(VALID_JWT_SECRET, VALID_MAIL_HOST);
        assertThatThrownBy(check::check).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void prodProfilindePublicBaseUrlNullIkenAcilistaIstisnaFirlatir() {
        prodProfil();
        when(props.publicBaseUrl()).thenReturn(null);
        StartupSafetyCheck check = create(VALID_JWT_SECRET, VALID_MAIL_HOST);
        assertThatThrownBy(check::check).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void prodProfilindePublicBaseUrlHttpsIkenAcilistaIstisnaFirlatmaz() {
        prodProfil();
        when(props.publicBaseUrl()).thenReturn("https://example.com");
        StartupSafetyCheck check = create(VALID_JWT_SECRET, VALID_MAIL_HOST);
        assertThatCode(check::check).doesNotThrowAnyException();
    }

    @Test
    void devProfilindePublicBaseUrlHttpsDegilseAcilistaIstisnaFirlatmaz() {
        devProfil();
        when(props.publicBaseUrl()).thenReturn("http://example.com");
        StartupSafetyCheck check = create(VALID_JWT_SECRET, VALID_MAIL_HOST);
        assertThatCode(check::check).doesNotThrowAnyException();
    }

    // ---- SMS ----

    @Test
    void prodProfilindeSmsAcikVeSaglayiciNetgsmDegilseAcilistaIstisnaFirlatir() {
        prodProfil();
        when(props.smsEnabled()).thenReturn(true);
        AppProperties.Sms sms = mock(AppProperties.Sms.class);
        when(sms.provider()).thenReturn("log");
        when(props.sms()).thenReturn(sms);
        StartupSafetyCheck check = create(VALID_JWT_SECRET, VALID_MAIL_HOST);
        assertThatThrownBy(check::check).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void prodProfilindeSmsAcikNetgsmVeEksikAyarlarlaAcilistaIstisnaFirlatir() {
        prodProfil();
        when(props.smsEnabled()).thenReturn(true);
        AppProperties.Sms sms = mock(AppProperties.Sms.class);
        when(sms.provider()).thenReturn("netgsm");
        when(sms.username()).thenReturn("");
        when(sms.password()).thenReturn("");
        when(sms.header()).thenReturn("");
        when(props.sms()).thenReturn(sms);
        StartupSafetyCheck check = create(VALID_JWT_SECRET, VALID_MAIL_HOST);
        assertThatThrownBy(check::check).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void prodProfilindeSmsAcikNetgsmVeTamAyarlarlaAcilistaIstisnaFirlatmaz() {
        prodProfil();
        when(props.smsEnabled()).thenReturn(true);
        AppProperties.Sms sms = mock(AppProperties.Sms.class);
        when(sms.provider()).thenReturn("netgsm");
        when(sms.username()).thenReturn("kullanici");
        when(sms.password()).thenReturn("parola");
        when(sms.header()).thenReturn("BASLIK");
        when(props.sms()).thenReturn(sms);
        StartupSafetyCheck check = create(VALID_JWT_SECRET, VALID_MAIL_HOST);
        assertThatCode(check::check).doesNotThrowAnyException();
    }

    @Test
    void prodProfilindeSmsKapaliykenAcilistaIstisnaFirlatmaz() {
        prodProfil();
        when(props.smsEnabled()).thenReturn(false);
        StartupSafetyCheck check = create(VALID_JWT_SECRET, VALID_MAIL_HOST);
        assertThatCode(check::check).doesNotThrowAnyException();
    }

    @Test
    void devProfilindeSmsAcikVeSaglayiciNetgsmDegilseAcilistaIstisnaFirlatmaz() {
        devProfil();
        when(props.smsEnabled()).thenReturn(true);
        AppProperties.Sms sms = mock(AppProperties.Sms.class);
        when(sms.provider()).thenReturn("log");
        when(props.sms()).thenReturn(sms);
        StartupSafetyCheck check = create(VALID_JWT_SECRET, VALID_MAIL_HOST);
        assertThatCode(check::check).doesNotThrowAnyException();
    }

    // ---- enabled=false ----

    @Test
    void enabledFalseIkenSorunluAyarlarlaBileAcilistaIstisnaFirlatmaz() {
        prodProfil();
        when(props.seedDemo()).thenReturn(true);
        StartupSafetyCheck check = new StartupSafetyCheck(
                props, env, StartupSafetyCheck.DEV_JWT_SECRET, "", false);
        assertThatCode(check::check).doesNotThrowAnyException();
    }
}
