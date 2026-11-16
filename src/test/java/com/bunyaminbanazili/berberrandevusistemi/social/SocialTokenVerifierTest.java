package com.bunyaminbanazili.berberrandevusistemi.social;

import com.bunyaminbanazili.berberrandevusistemi.exception.BadRequestException;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.Test;

import javax.crypto.SecretKey;
import java.time.Instant;
import java.util.List;

import static com.bunyaminbanazili.berberrandevusistemi.social.SocialTestTokens.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SocialTokenVerifierTest {

    private final SocialTokenVerifier verifier = new SocialTokenVerifier(keySource(),
            new SocialProperties(List.of(GOOGLE_AUD), List.of(APPLE_AUD)));

    private static final String G = "https://accounts.google.com";
    private static final Instant SOON = Instant.now().plusSeconds(600);

    @Test
    void gecerli_google_jetonu_kimlik_doner_eposta_kucuk_harf() {
        SocialIdentity id = verifier.verify(SocialProvider.GOOGLE, google("g-1", "Ali@Ornek.com"));
        assertThat(id.subject()).isEqualTo("g-1");
        assertThat(id.email()).isEqualTo("ali@ornek.com");
        assertThat(id.provider()).isEqualTo(SocialProvider.GOOGLE);
    }

    @Test
    void gecerli_apple_jetonu_metin_true_ile_kabul() {
        assertThat(verifier.verify(SocialProvider.APPLE, apple("a-1", "x@privaterelay.appleid.com")).subject()).isEqualTo("a-1");
    }

    @Test
    void baska_uygulamaya_verilmis_jeton_reddedilir() {
        String t = token(G, "baska-uygulama", "g-1", "a@b.com", true, SOON, KEYS.getPrivate());
        assertThatThrownBy(() -> verifier.verify(SocialProvider.GOOGLE, t)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void yanlis_yayinci_reddedilir() {
        String t = token("https://evil.example", GOOGLE_AUD, "g-1", "a@b.com", true, SOON, KEYS.getPrivate());
        assertThatThrownBy(() -> verifier.verify(SocialProvider.GOOGLE, t)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void google_jetonu_apple_olarak_kabul_edilmez() {
        assertThatThrownBy(() -> verifier.verify(SocialProvider.APPLE, google("g-1", "a@b.com"))).isInstanceOf(BadRequestException.class);
    }

    @Test
    void suresi_dolmus_jeton_reddedilir() {
        String t = token(G, GOOGLE_AUD, "g-1", "a@b.com", true, Instant.now().minusSeconds(3600), KEYS.getPrivate());
        assertThatThrownBy(() -> verifier.verify(SocialProvider.GOOGLE, t)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void baska_anahtarla_imzali_jeton_reddedilir() {
        String t = token(G, GOOGLE_AUD, "g-1", "a@b.com", true, SOON, OTHER_KEYS.getPrivate());
        assertThatThrownBy(() -> verifier.verify(SocialProvider.GOOGLE, t)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void hmac_ile_imzali_veya_imzasiz_jeton_reddedilir() {
        SecretKey hmac = Jwts.SIG.HS256.key().build();
        String hs = Jwts.builder().header().keyId("k1").and().issuer(G).audience().add(GOOGLE_AUD).and()
                .subject("g-1").claim("email", "a@b.com").claim("email_verified", true)
                .expiration(java.util.Date.from(SOON)).signWith(hmac).compact();
        String none = Jwts.builder().issuer(G).audience().add(GOOGLE_AUD).and().subject("g-1")
                .claim("email", "a@b.com").claim("email_verified", true).expiration(java.util.Date.from(SOON)).compact();
        assertThatThrownBy(() -> verifier.verify(SocialProvider.GOOGLE, hs)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> verifier.verify(SocialProvider.GOOGLE, none)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> verifier.verify(SocialProvider.GOOGLE, "bozuk.jeton")).isInstanceOf(BadRequestException.class);
    }

    @Test
    void dogrulanmamis_veya_eksik_eposta_reddedilir() {
        String unverified = token(G, GOOGLE_AUD, "g-1", "a@b.com", false, SOON, KEYS.getPrivate());
        String noEmail = token(G, GOOGLE_AUD, "g-1", null, true, SOON, KEYS.getPrivate());
        assertThatThrownBy(() -> verifier.verify(SocialProvider.GOOGLE, unverified)).hasMessageContaining("doğrulanmamış");
        assertThatThrownBy(() -> verifier.verify(SocialProvider.GOOGLE, noEmail)).hasMessageContaining("e-posta paylaşmadı");
    }

    @Test
    void ayar_bossa_saglayici_kapali() {
        SocialTokenVerifier off = new SocialTokenVerifier(keySource(), new SocialProperties(List.of(" "), null));
        assertThatThrownBy(() -> off.verify(SocialProvider.GOOGLE, google("g-1", "a@b.com"))).hasMessageContaining("kapalı");
        assertThatThrownBy(() -> off.verify(SocialProvider.APPLE, apple("a-1", "a@b.com"))).hasMessageContaining("kapalı");
    }
}
