package com.bunyaminbanazili.berberrandevusistemi.ratelimit;

import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.bunyaminbanazili.berberrandevusistemi.config.UploadHeadersFilter;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EncodedPathRateLimitTest {

    private static final Instant BASE = Instant.parse("2024-01-01T00:00:00Z");

    private static RateLimitFilter newFilter() {
        AppProperties props = mock(AppProperties.class);
        AppProperties.RateLimit rl = new AppProperties.RateLimit(
                true, "2/1", "1/1", "2/1", "2/1", "2/1", "2/1", "2/1", "2/1");
        when(props.rateLimit()).thenReturn(rl);
        return new RateLimitFilter(props, Clock.fixed(BASE, ZoneOffset.UTC), new ObjectMapper());
    }

    private static MockHttpServletRequest request(String method, String uri, String ip) {
        MockHttpServletRequest req = new MockHttpServletRequest(method, uri);
        req.setRemoteAddr(ip);
        return req;
    }

    @Test
    void yuzdeKodluLoginAyniKovayaSayilir() throws Exception {
        RateLimitFilter filter = newFilter();
        String ip = "10.0.0.1";

        MockFilterChain c1 = new MockFilterChain();
        filter.doFilter(request("POST", "/api/auth/login", ip), new MockHttpServletResponse(), c1);
        assertThat(c1.getRequest()).isNotNull();

        MockFilterChain c2 = new MockFilterChain();
        filter.doFilter(request("POST", "/api/auth/%6cogin", ip), new MockHttpServletResponse(), c2);
        assertThat(c2.getRequest()).isNotNull();

        MockFilterChain blocked = new MockFilterChain();
        MockHttpServletResponse res = new MockHttpServletResponse();
        filter.doFilter(request("POST", "/api/auth/log%69n", ip), res, blocked);
        assertThat(blocked.getRequest()).isNull();
        assertThat(res.getStatus()).isEqualTo(429);
    }

    @Test
    void noktaliVirgulParametresiAyniKovayaSayilir() throws Exception {
        RateLimitFilter filter = newFilter();
        String ip = "10.0.0.1";

        MockFilterChain c1 = new MockFilterChain();
        filter.doFilter(request("POST", "/api/auth/login", ip), new MockHttpServletResponse(), c1);
        assertThat(c1.getRequest()).isNotNull();

        MockFilterChain c2 = new MockFilterChain();
        filter.doFilter(request("POST", "/api/auth/login;x=1", ip), new MockHttpServletResponse(), c2);
        assertThat(c2.getRequest()).isNotNull();

        MockFilterChain blocked = new MockFilterChain();
        MockHttpServletResponse res = new MockHttpServletResponse();
        filter.doFilter(request("POST", "/api/auth/login", ip), res, blocked);
        assertThat(blocked.getRequest()).isNull();
        assertThat(res.getStatus()).isEqualTo(429);
    }

    @Test
    void rescheduleCancelKovasinaSayilir() throws Exception {
        RateLimitFilter filter = newFilter();
        String ip = "10.0.0.1";

        MockFilterChain c1 = new MockFilterChain();
        filter.doFilter(request("POST", "/api/public/appointments/abc/cancel", ip), new MockHttpServletResponse(), c1);
        assertThat(c1.getRequest()).isNotNull();

        MockFilterChain c2 = new MockFilterChain();
        filter.doFilter(request("POST", "/api/public/appointments/abc/reschedule", ip), new MockHttpServletResponse(), c2);
        assertThat(c2.getRequest()).isNotNull();

        MockFilterChain blocked = new MockFilterChain();
        MockHttpServletResponse res = new MockHttpServletResponse();
        filter.doFilter(request("POST", "/api/public/appointments/abc/reschedule", ip), res, blocked);
        assertThat(blocked.getRequest()).isNull();
        assertThat(res.getStatus()).isEqualTo(429);
    }

    @Test
    void yuzdeKodluUploadsYolundaBasliklarYazilir() throws Exception {
        UploadHeadersFilter filter = new UploadHeadersFilter();
        MockHttpServletRequest req = request("GET", "/%75ploads/a.jpg", "10.0.0.1");
        MockHttpServletResponse res = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(req, res, chain);

        assertThat(res.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
    }
}
