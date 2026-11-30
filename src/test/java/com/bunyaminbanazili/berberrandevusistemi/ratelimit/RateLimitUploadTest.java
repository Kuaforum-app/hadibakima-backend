package com.bunyaminbanazili.berberrandevusistemi.ratelimit;

import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RateLimitUploadTest {

    private static final Instant BASE = Instant.parse("2024-01-01T00:00:00Z");

    private static final class MutableClock extends Clock {
        private Instant instant;
        private final ZoneId zone;

        MutableClock(Instant instant, ZoneId zone) {
            this.instant = instant;
            this.zone = zone;
        }

        void advance(Duration d) {
            this.instant = this.instant.plus(d);
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return new MutableClock(instant, zone);
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }

    private static RateLimitFilter newFilter(Clock clock) {
        AppProperties props = mock(AppProperties.class);
        // RateLimit: enabled, login, register, passwordReset, emailCode, booking, cancel, publicRead, upload
        AppProperties.RateLimit rl = new AppProperties.RateLimit(
                true,
                "100/1",   // login
                "100/1",   // register
                "100/1",   // passwordReset
                "100/1",   // emailCode
                "100/1",   // booking
                "100/1",   // cancel
                "100/1",   // publicRead
                "2/1"      // upload: 2 istek / dakika
        );
        when(props.rateLimit()).thenReturn(rl);
        return new RateLimitFilter(props, clock, new ObjectMapper());
    }

    private static RateLimitFilter newFilter() {
        return newFilter(Clock.fixed(BASE, ZoneOffset.UTC));
    }

    private static MockHttpServletRequest request(String method, String uri, String ip) {
        MockHttpServletRequest req = new MockHttpServletRequest(method, uri);
        req.setRemoteAddr(ip);
        return req;
    }

    @Test
    void ayniIPdenIkiPanelUploadGecerUcuncu429() throws Exception {
        RateLimitFilter filter = newFilter();
        String ip = "10.0.0.50";

        // 1. istek
        MockFilterChain chain1 = new MockFilterChain();
        MockHttpServletResponse res1 = new MockHttpServletResponse();
        filter.doFilter(request("POST", "/api/panel/uploads", ip), res1, chain1);
        assertThat(chain1.getRequest()).isNotNull();
        assertThat(res1.getStatus()).isEqualTo(200);

        // 2. istek
        MockFilterChain chain2 = new MockFilterChain();
        MockHttpServletResponse res2 = new MockHttpServletResponse();
        filter.doFilter(request("POST", "/api/panel/uploads", ip), res2, chain2);
        assertThat(chain2.getRequest()).isNotNull();
        assertThat(res2.getStatus()).isEqualTo(200);

        // 3. istek -> 429
        MockFilterChain chain3 = new MockFilterChain();
        MockHttpServletResponse res3 = new MockHttpServletResponse();
        filter.doFilter(request("POST", "/api/panel/uploads", ip), res3, chain3);
        assertThat(chain3.getRequest()).isNull();
        assertThat(res3.getStatus()).isEqualTo(429);
        assertThat(res3.getHeader("Retry-After")).isNotNull();
    }

    @Test
    void panelOwnerAdminAyniUploadKovasiniPaylasir() throws Exception {
        RateLimitFilter filter = newFilter();
        String ip = "10.0.0.51";

        // 1. panel upload
        MockFilterChain c1 = new MockFilterChain();
        filter.doFilter(request("POST", "/api/panel/uploads", ip), new MockHttpServletResponse(), c1);
        assertThat(c1.getRequest()).isNotNull();

        // 2. owner business media
        MockFilterChain c2 = new MockFilterChain();
        filter.doFilter(request("POST", "/api/owner/business/media", ip), new MockHttpServletResponse(), c2);
        assertThat(c2.getRequest()).isNotNull();

        // 3. admin businesses/5/media -> 429 (kotası doldu)
        MockFilterChain c3 = new MockFilterChain();
        MockHttpServletResponse res3 = new MockHttpServletResponse();
        filter.doFilter(request("POST", "/api/admin/businesses/5/media", ip), res3, c3);
        assertThat(c3.getRequest()).isNull();
        assertThat(res3.getStatus()).isEqualTo(429);
    }

    @Test
    void refreshKendiKovasiIleCalisir() throws Exception {
        RateLimitFilter filter = newFilter();
        String ip = "10.0.0.52";

        // refresh kuralı da "2/1" (upload ile aynı spec)
        // 1. refresh
        MockFilterChain c1 = new MockFilterChain();
        filter.doFilter(request("POST", "/api/auth/refresh", ip), new MockHttpServletResponse(), c1);
        assertThat(c1.getRequest()).isNotNull();

        // 2. refresh
        MockFilterChain c2 = new MockFilterChain();
        filter.doFilter(request("POST", "/api/auth/refresh", ip), new MockHttpServletResponse(), c2);
        assertThat(c2.getRequest()).isNotNull();

        // 3. refresh -> 429
        MockFilterChain c3 = new MockFilterChain();
        MockHttpServletResponse res3 = new MockHttpServletResponse();
        filter.doFilter(request("POST", "/api/auth/refresh", ip), res3, c3);
        assertThat(c3.getRequest()).isNull();
        assertThat(res3.getStatus()).isEqualTo(429);
    }

    @Test
    void getPanelUploadsSayilmaz() throws Exception {
        RateLimitFilter filter = newFilter();
        String ip = "10.0.0.53";

        // 3 GET isteği hepsi geçmeli (upload kovası sadece POST)
        for (int i = 0; i < 3; i++) {
            MockFilterChain chain = new MockFilterChain();
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(request("GET", "/api/panel/uploads", ip), res, chain);
            assertThat(chain.getRequest()).isNotNull();
            assertThat(res.getStatus()).isEqualTo(200);
        }
    }
}
