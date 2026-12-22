package com.bunyaminbanazili.berberrandevusistemi.config;

import com.bunyaminbanazili.berberrandevusistemi.ratelimit.RateLimitFilter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * /uploads/** altındaki dosyalar herkese açıktır (işletme vitrini, portfolyo). Ancak bir dosyanın
 * tarayıcıda HTML/JS olarak YORUMLANMASI engellenmelidir: aksi halde yüklenen bir dosya
 * aynı kaynak altında kod çalıştırabilir (depolanmış XSS).
 *
 * Eklenen başlıklar:
 * <ul>
 *   <li>{@code X-Content-Type-Options: nosniff} — tarayıcı içeriğe bakıp tür tahmin etmesin.</li>
 *   <li>{@code Content-Security-Policy: default-src 'none'; sandbox} — dosya belge olarak açılsa bile
 *       betik çalışmaz, dış kaynak yüklenmez.</li>
 *   <li>{@code Cross-Origin-Resource-Policy: cross-origin} — PWA ve uygulama farklı kökenden
 *       (geliştirmede 5173 → 8080) görsel çekebilsin.</li>
 *   <li>{@code Cache-Control: public, max-age=31536000, immutable} — dosya adları UUID olduğu için
 *       içerik hiç değişmez; tarayıcı/CDN önbelleği güvenle uzun tutulur.</li>
 * </ul>
 */
@Component
public class UploadHeadersFilter extends OncePerRequestFilter {

    private static final String PREFIX = "/uploads/";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (RateLimitFilter.path(request).startsWith(PREFIX)) {
            response.setHeader("X-Content-Type-Options", "nosniff");
            response.setHeader("Content-Security-Policy", "default-src 'none'; sandbox");
            response.setHeader("Cross-Origin-Resource-Policy", "cross-origin");
            response.setHeader("X-Frame-Options", "DENY");
            response.setHeader("Cache-Control", "public, max-age=31536000, immutable");
        }
        chain.doFilter(request, response);
    }
}
