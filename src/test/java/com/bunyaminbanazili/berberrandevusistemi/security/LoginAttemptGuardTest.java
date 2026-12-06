package com.bunyaminbanazili.berberrandevusistemi.security;

import com.bunyaminbanazili.berberrandevusistemi.exception.TooManyRequestsException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LoginAttemptGuardTest {

    /** İleri alınabilen saat: aynı guard nesnesi zamanın geçtiğini görsün. */
    static final class MovableClock extends Clock {
        private Instant now;
        MovableClock(Instant start) { this.now = start; }
        void advance(Duration d) { now = now.plus(d); }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    private static final String EMAIL = "test@example.com";
    private static final String IP_A = "192.168.1.1";
    private static final String IP_B = "192.168.1.2";

    private MovableClock clock;
    private LoginAttemptGuard guard;

    @BeforeEach
    void setUp() {
        clock = new MovableClock(Instant.parse("2026-01-15T10:00:00Z"));
        guard = new LoginAttemptGuard(clock, true);
    }

    private void fail(int times, String email) {
        for (int i = 0; i < times; i++) {
            guard.checkAllowed(email);
            guard.recordFailure(email);
        }
    }

    private void failWithIp(int times, String email, String ip) {
        for (int i = 0; i < times; i++) {
            guard.checkAllowed(email, ip);
            guard.recordFailure(email, ip);
        }
    }

    @Test
    void dortHataSonrasiHalaIzinVar() {
        fail(4, EMAIL);
        assertThatCode(() -> guard.checkAllowed(EMAIL)).doesNotThrowAnyException();
    }

    @Test
    void besinciHataHesabiKilitler() {
        fail(5, EMAIL);
        assertThatThrownBy(() -> guard.checkAllowed(EMAIL))
                .isInstanceOf(TooManyRequestsException.class)
                .hasMessageContaining("30 saniye sonra tekrar dene");
    }

    @Test
    void kilit30SaniyeSonraAcilir() {
        fail(5, EMAIL);
        clock.advance(Duration.ofSeconds(29));
        assertThatThrownBy(() -> guard.checkAllowed(EMAIL))
                .isInstanceOf(TooManyRequestsException.class)
                .hasMessageContaining("saniye");
        clock.advance(Duration.ofSeconds(2));
        assertThatCode(() -> guard.checkAllowed(EMAIL)).doesNotThrowAnyException();
    }

    @Test
    void kilitAcilincaSayacSifirdanBaslar() {
        fail(5, EMAIL);
        clock.advance(Duration.ofSeconds(31));
        fail(4, EMAIL);
        assertThatCode(() -> guard.checkAllowed(EMAIL)).doesNotThrowAnyException();
    }

    @Test
    void basariliGirisSayaciSifirlar() {
        fail(4, EMAIL);
        guard.recordSuccess(EMAIL);
        fail(4, EMAIL);
        assertThatCode(() -> guard.checkAllowed(EMAIL)).doesNotThrowAnyException();
    }

    @Test
    void eskiHatalarPencereDisindaSayilmaz() {
        fail(4, EMAIL);
        clock.advance(Duration.ofMinutes(15).plusSeconds(1));
        fail(4, EMAIL);
        assertThatCode(() -> guard.checkAllowed(EMAIL)).doesNotThrowAnyException();
    }

    @Test
    void buyukKucukHarfAyniHesap() {
        fail(5, "  Test@Example.COM ");
        assertThatThrownBy(() -> guard.checkAllowed(EMAIL))
                .isInstanceOf(TooManyRequestsException.class);
    }

    @Test
    void baskaHesapEtkilenmez() {
        fail(5, EMAIL);
        assertThatCode(() -> guard.checkAllowed("baska@example.com")).doesNotThrowAnyException();
    }

    @Test
    void kapaliykenHicKilitlemez() {
        LoginAttemptGuard kapali = new LoginAttemptGuard(clock, false);
        for (int i = 0; i < 10; i++) {
            kapali.checkAllowed(EMAIL);
            kapali.recordFailure(EMAIL);
        }
        assertThatCode(() -> kapali.checkAllowed(EMAIL)).doesNotThrowAnyException();
    }

    // Yeni testler
    @Test
    void ipBazliKilitBaskaIpEngellemez() {
        // IP A'dan 5 hata -> A kilitli
        failWithIp(5, EMAIL, IP_A);
        assertThatThrownBy(() -> guard.checkAllowed(EMAIL, IP_A))
                .isInstanceOf(TooManyRequestsException.class);

        // IP B'den aynı e-posta girebilmeli
        assertThatCode(() -> guard.checkAllowed(EMAIL, IP_B)).doesNotThrowAnyException();
        failWithIp(4, EMAIL, IP_B);
        assertThatCode(() -> guard.checkAllowed(EMAIL, IP_B)).doesNotThrowAnyException();
    }

    @Test
    void farkliIplerdenToplam30HataGlobalKilit() {
        // 6 farklı IP'den her biri 5'er hata = 30 hata
        for (int i = 0; i < 6; i++) {
            String ip = "10.0.0." + i;
            failWithIp(5, EMAIL, ip);
            // Her IP kendi başına kilitli olmalı
            assertThatThrownBy(() -> guard.checkAllowed(EMAIL, ip))
                    .isInstanceOf(TooManyRequestsException.class);
        }

        // 30. hata sonrası global kilit devreye girmeli
        // Yeni bir IP denediğinde global kilit yüzünden engellenmeli
        assertThatThrownBy(() -> guard.checkAllowed(EMAIL, "10.0.0.100"))
                .isInstanceOf(TooManyRequestsException.class);
    }

    @Test
    void recordSuccessIpKilidiniAcmazGlobalSayaciSifirlanmaz() {
        // IP A'dan 4 hata
        failWithIp(4, EMAIL, IP_A);
        // IP B'den 4 hata
        failWithIp(4, EMAIL, IP_B);

        // IP B başarıyla girdi -> sadece B'nin IP kaydı silinir
        guard.recordSuccess(EMAIL, IP_B);

        // IP A hala 4 hatası var, 1 daha yapınca kilitlenmeli
        guard.checkAllowed(EMAIL, IP_A);
        guard.recordFailure(EMAIL, IP_A);
        assertThatThrownBy(() -> guard.checkAllowed(EMAIL, IP_A))
                .isInstanceOf(TooManyRequestsException.class);

        // IP B sıfırdan başlar
        failWithIp(4, EMAIL, IP_B);
        assertThatCode(() -> guard.checkAllowed(EMAIL, IP_B)).doesNotThrowAnyException();
    }

    @Test
    void resetTumKayitlariTemizler() {
        // IP A'dan 5 hata -> kilitli
        failWithIp(5, EMAIL, IP_A);
        // IP B'dan 5 hata -> kilitli
        failWithIp(5, EMAIL, IP_B);
        // Global sayaç 10

        // Reset
        guard.reset(EMAIL);

        // Herkes girebilmeli
        assertThatCode(() -> guard.checkAllowed(EMAIL, IP_A)).doesNotThrowAnyException();
        assertThatCode(() -> guard.checkAllowed(EMAIL, IP_B)).doesNotThrowAnyException();
        assertThatCode(() -> guard.checkAllowed(EMAIL, "10.0.0.1")).doesNotThrowAnyException();
    }

    @Test
    void onbesDakikaSonraKilitKalkar() {
        failWithIp(5, EMAIL, IP_A);
        assertThatThrownBy(() -> guard.checkAllowed(EMAIL, IP_A))
                .isInstanceOf(TooManyRequestsException.class);

        clock.advance(Duration.ofMinutes(15).plusSeconds(1));

        // Kilit kalkmalı
        assertThatCode(() -> guard.checkAllowed(EMAIL, IP_A)).doesNotThrowAnyException();
    }

    @Test
    void nullIpBilinmiyorOlarakIslenir() {
        // null IP ile 5 hata
        for (int i = 0; i < 5; i++) {
            guard.checkAllowed(EMAIL, null);
            guard.recordFailure(EMAIL, null);
        }
        // "unknown" IP kilitli olmalı
        assertThatThrownBy(() -> guard.checkAllowed(EMAIL, null))
                .isInstanceOf(TooManyRequestsException.class);

        // Farklı bir IP girebilmeli
        assertThatCode(() -> guard.checkAllowed(EMAIL, IP_A)).doesNotThrowAnyException();
    }

    @Test
    void eskiMetotlarYeniMetotlariCagirir() {
        // Eski tek parametreli metotlar "unknown" IP kullanmalı
        fail(5, EMAIL); // 5 hata -> unknown IP kilitli
        assertThatThrownBy(() -> guard.checkAllowed(EMAIL))
                .isInstanceOf(TooManyRequestsException.class);

        // Farklı IP ile girebilmeli
        assertThatCode(() -> guard.checkAllowed(EMAIL, IP_A)).doesNotThrowAnyException();
    }

    // Kademe testleri
    @Test
    void ilkKilit30SaniyeIkinciKilit2Dakika() {
        // İlk 5 hata -> 30 sn kilit
        failWithIp(5, EMAIL, IP_A);
        assertThatThrownBy(() -> guard.checkAllowed(EMAIL, IP_A))
                .isInstanceOf(TooManyRequestsException.class)
                .hasMessageContaining("30 saniye");

        clock.advance(Duration.ofSeconds(31));
        // Kilit açıldı, 5 hata daha -> 2 dk kilit
        failWithIp(5, EMAIL, IP_A);
        assertThatThrownBy(() -> guard.checkAllowed(EMAIL, IP_A))
                .isInstanceOf(TooManyRequestsException.class)
                .hasMessageContaining("2 dakika");

        clock.advance(Duration.ofSeconds(119));
        assertThatThrownBy(() -> guard.checkAllowed(EMAIL, IP_A))
                .isInstanceOf(TooManyRequestsException.class);
        clock.advance(Duration.ofSeconds(2));
        assertThatCode(() -> guard.checkAllowed(EMAIL, IP_A)).doesNotThrowAnyException();
    }

    @Test
    void ucuncuKilit5DakikaDorduncuKilit15DakikaSonra15DakikaKalir() {
        // 1. kilit: 30 sn
        failWithIp(5, EMAIL, IP_A);
        clock.advance(Duration.ofSeconds(31));

        // 2. kilit: 2 dk
        failWithIp(5, EMAIL, IP_A);
        clock.advance(Duration.ofMinutes(2).plusSeconds(1));

        // 3. kilit: 5 dk
        failWithIp(5, EMAIL, IP_A);
        assertThatThrownBy(() -> guard.checkAllowed(EMAIL, IP_A))
                .isInstanceOf(TooManyRequestsException.class)
                .hasMessageContaining("5 dakika");
        clock.advance(Duration.ofMinutes(5).plusSeconds(1));

        // 4. kilit: 15 dk
        failWithIp(5, EMAIL, IP_A);
        assertThatThrownBy(() -> guard.checkAllowed(EMAIL, IP_A))
                .isInstanceOf(TooManyRequestsException.class)
                .hasMessageContaining("15 dakika");
        clock.advance(Duration.ofMinutes(15).plusSeconds(1));

        // 5. kilit: yine 15 dk (son kademede kalır)
        failWithIp(5, EMAIL, IP_A);
        assertThatThrownBy(() -> guard.checkAllowed(EMAIL, IP_A))
                .isInstanceOf(TooManyRequestsException.class)
                .hasMessageContaining("15 dakika");
    }

    @Test
    void basariliGirisSeviyeyiSifirlarSonrakiKilitYine30Saniye() {
        // 1. kilit: 30 sn
        failWithIp(5, EMAIL, IP_A);
        clock.advance(Duration.ofSeconds(31));

        // Başarılı giriş -> seviye sıfırlanır
        guard.recordSuccess(EMAIL, IP_A);

        // Tekrar 5 hata -> yine 30 sn (seviye 0'dan başlar)
        failWithIp(5, EMAIL, IP_A);
        assertThatThrownBy(() -> guard.checkAllowed(EMAIL, IP_A))
                .isInstanceOf(TooManyRequestsException.class)
                .hasMessageContaining("30 saniye");
    }

    @Test
    void istisnaninRetryAfterSecondsKalanSaniyeIleEsit() {
        failWithIp(5, EMAIL, IP_A);
        TooManyRequestsException ex = catchThrowableOfType(TooManyRequestsException.class,
                () -> guard.checkAllowed(EMAIL, IP_A));
        assertThat(ex).isNotNull();
        assertThat(ex.getRetryAfterSeconds()).isEqualTo(30L);
    }

    @Test
    void globalKilit15DakikaVeRetryAfterDakikaCinsinden() {
        // 6 farklı IP'den 5'er hata = 30 hata -> global kilit
        for (int i = 0; i < 6; i++) {
            failWithIp(5, EMAIL, "10.0.0." + i);
        }
        TooManyRequestsException ex = catchThrowableOfType(TooManyRequestsException.class,
                () -> guard.checkAllowed(EMAIL, "10.0.0.100"));
        assertThat(ex).isNotNull();
        assertThat(ex.getRetryAfterSeconds()).isEqualTo(900L);
        assertThat(ex.getMessage()).contains("15 dakika");
    }
}
