package com.bunyaminbanazili.berberrandevusistemi.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Tüm yanıtlara temel güvenlik başlıkları ekler.
 *
 * Canlıda bu başlıkları Caddy de ekliyor; ancak backend doğrudan (vekil olmadan) açıldığında
 * ya da Caddy yapılandırması bozulduğunda koruma kaybolmasın diye uygulama tarafında da
 * savunma katmanı olarak durur. Çift başlık sorun değildir: Caddy aynı adı öncelikli yazar.
 *
 * CSP burada VERİLMEZ: işletme paylaşım sayfası ve QR uçları HTML/PNG üretiyor; genel bir
 * {@code default-src 'none'} onları kırardı. Dosya yayını için CSP'yi
 * {@link UploadHeadersFilter} uygular.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class SecurityHeadersFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        // Tarayıcı içeriğe bakıp tür tahmin etmesin (yanlış yorumlanan dosya = XSS yolu)
        response.setHeader("X-Content-Type-Options", "nosniff");
        // Sayfa başka bir sitede çerçeve içine alınamasın (clickjacking)
        response.setHeader("X-Frame-Options", "DENY");
        response.setHeader("Referrer-Policy", "strict-origin-when-cross-origin");
        response.setHeader("Permissions-Policy", "geolocation=(self), camera=(), microphone=()");
        response.setHeader("Cross-Origin-Opener-Policy", "same-origin");
        chain.doFilter(request, response);
    }
}
