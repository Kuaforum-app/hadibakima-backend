package com.bunyaminbanazili.berberrandevusistemi.ratelimit;

import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.bunyaminbanazili.berberrandevusistemi.exception.ApiErrorResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * IP başına hız sınırı: giriş denemesi (kaba kuvvet), sahte kayıt, randevu isteği spam'i ve kod tahmini için.
 * Aşılırsa 429 ve standart hata gövdesi döner; Retry-After başlığı kaç saniye beklenmesi gerektiğini söyler.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class RateLimitFilter extends OncePerRequestFilter {

    private static final UrlPathHelper PATH_HELPER = new UrlPathHelper();

    private record Bucket(String name, Predicate<HttpServletRequest> matches, RateLimiter.Rule rule, String message) {
    }

    private final boolean enabled;
    private final List<Bucket> buckets = new ArrayList<>();
    private final RateLimiter limiter;
    private final ObjectMapper json;

    public RateLimitFilter(AppProperties props, Clock clock, ObjectMapper json) {
        this.json = json;
        this.limiter = new RateLimiter(clock);
        AppProperties.RateLimit r = props.rateLimit();
        this.enabled = r != null && r.enabled();
        if (r == null) return;
        String wait = "Çok fazla deneme yaptınız. Lütfen biraz sonra tekrar deneyin.";
        add("login", post("/api/auth/login").or(post("/api/auth/social")), r.login(), wait);
        add("register", post("/api/auth/register-business").or(post("/api/auth/join")).or(post("/api/auth/social/register")), r.register(), wait);
        // Davet kodu tahminini zorlaştırır (giriş ile aynı sınır)
        add("invite", req -> "GET".equals(req.getMethod()) && path(req).startsWith("/api/auth/invites/"), r.login(), wait);
        add("reset", post("/api/auth/forgot-password").or(post("/api/auth/verify-reset-code")).or(post("/api/auth/reset-password")), r.passwordReset(), wait);
        add("code", post("/api/auth/verify-email").or(post("/api/auth/resend-verification")), r.emailCode(), wait);
        // Her istek iyzico'da form açar; kötüye kullanımı sınırlar.
        add("card", post("/api/owner/card-subscription/checkout").or(post("/api/owner/card-subscription/card")), r.emailCode(), wait);
        add("booking", req -> isPost(req) && path(req).matches("/api/public/businesses/[^/]+/appointments"),
                r.booking(), "Kısa sürede çok fazla randevu isteği gönderildi. Lütfen daha sonra tekrar deneyin.");
        add("cancel", req -> isPost(req) && path(req).matches("/api/public/appointments/[^/]+/(cancel|reschedule|proposal/(accept|decline))"), r.cancel(), wait);
        add("refresh", post("/api/auth/refresh"), r.upload(), wait);
        // Çalınmış jetonla mevcut şifre denenmesin: şifre isteyen oturumlu uçlar (sıfırlama ile aynı sınır)
        add("password", post("/api/auth/change-password").or(post("/api/panel/me/delete-account")), r.passwordReset(), wait);
        // Disk doldurma freni: tüm yükleme uçları (panel tek dosya, portfolyo, sahip ve yönetici medyası)
        add("upload", req -> isPost(req) && (path(req).equals("/api/panel/uploads")
                        || path(req).equals("/api/panel/me/portfolio")
                        || path(req).equals("/api/owner/business/media")
                        || path(req).matches("/api/admin/businesses/[^/]+/media")),
                r.upload(), "Kısa sürede çok fazla dosya yüklendi. Lütfen biraz sonra tekrar deneyin.");
        add("public", req -> "GET".equals(req.getMethod())
                        && (path(req).startsWith("/api/public/") || path(req).startsWith("/paylas/")
                        || path(req).startsWith("/thumbs/")),
                r.publicRead(), wait);
    }

    private void add(String name, Predicate<HttpServletRequest> matches, String spec, String message) {
        RateLimiter.Rule rule = RateLimiter.Rule.parse(spec);
        if (rule != null) buckets.add(new Bucket(name, matches, rule, message));
    }

    private static boolean isPost(HttpServletRequest r) {
        return "POST".equals(r.getMethod());
    }

    private static Predicate<HttpServletRequest> post(String path) {
        return r -> isPost(r) && path.equals(path(r));
    }

    /**
     * İsteğin uygulama içi yolunu döner: yüzde kodlaması çözülür, {@code ;parametre} kısmı atılır.
     * Spring'in eşleştirmede kullandığı yolla aynıdır; ham {@code getRequestURI()} ile karşılaştırmak
     * {@code /api/auth/%6cogin} gibi kodlu adreslerin sınırı atlamasına yol açar.
     */
    public static String path(HttpServletRequest request) {
        return PATH_HELPER.getPathWithinApplication(request);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !enabled || buckets.isEmpty();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        for (Bucket b : buckets) {
            if (!b.matches().test(request)) continue;
            // server.forward-headers-strategy=native ile vekil arkasında da gerçek istemci IP'sidir
            RateLimiter.Decision d = limiter.check(b.name() + "|" + clientKey(request.getRemoteAddr()), b.rule());
            if (!d.allowed()) {
                response.setStatus(429);
                response.setHeader("Retry-After", String.valueOf(d.retryAfterSeconds()));
                response.setContentType("application/json");
                response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                json.writeValue(response.getOutputStream(), new ApiErrorResponse(429, b.message()));
                return;
            }
            break; // her istek tek kovaya sayılır (ilk eşleşen)
        }
        chain.doFilter(request, response);
    }

    /**
     * IPv4: adresin kendisi. IPv6: ilk 64 bit (/64 blok); tek kullanıcı genelde bütün bloğa sahip
     * olduğu için adres değiştirerek sınırı aşamasın. Adres zaten sayısal olduğundan DNS sorgusu yapılmaz.
     */
    public static String clientKey(String addr) {
        if (addr == null || addr.indexOf(':') < 0) return addr;
        try {
            byte[] b = java.net.InetAddress.getByName(addr).getAddress();
            if (b.length != 16) return addr;
            StringBuilder sb = new StringBuilder("v6:");
            for (int i = 0; i < 8; i++) sb.append(String.format("%02x", b[i]));
            return sb.toString();
        } catch (java.net.UnknownHostException e) {
            return addr;
        }
    }
}
