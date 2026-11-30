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

class RateLimitFilterTest {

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

    private static RateLimitFilter newFilter(boolean enabled, Clock clock) {
        AppProperties props = mock(AppProperties.class);
        AppProperties.RateLimit rl = new AppProperties.RateLimit(
                enabled, "2/1", "1/1", "2/1", "2/1", "2/1", "2/1", "2/1", "2/1");
        when(props.rateLimit()).thenReturn(rl);
        return new RateLimitFilter(props, clock, new ObjectMapper());
    }

    private static RateLimitFilter newFilter(boolean enabled) {
        return newFilter(enabled, Clock.fixed(BASE, ZoneOffset.UTC));
    }

    private static MockHttpServletRequest request(String method, String uri, String ip) {
        MockHttpServletRequest req = new MockHttpServletRequest(method, uri);
        req.setRemoteAddr(ip);
        return req;
    }

    @Test
    void loginSinirindaIkiIstekGecerUcuncusu429Doner() throws Exception {
        MutableClock clock = new MutableClock(BASE, ZoneOffset.UTC);
        RateLimitFilter filter = newFilter(true, clock);
        String ip = "10.0.0.1";

        for (int i = 0; i < 2; i++) {
            MockFilterChain chain = new MockFilterChain();
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(request("POST", "/api/auth/login", ip), res, chain);
            assertThat(chain.getRequest()).isNotNull();
            assertThat(res.getStatus()).isEqualTo(200);
        }

        MockFilterChain blocked = new MockFilterChain();
        MockHttpServletResponse res = new MockHttpServletResponse();
        filter.doFilter(request("POST", "/api/auth/login", ip), res, blocked);
        assertThat(blocked.getRequest()).isNull();
        assertThat(res.getStatus()).isEqualTo(429);
        assertThat(res.getHeader("Retry-After")).isNotNull();

        clock.advance(Duration.ofMinutes(2));
        MockFilterChain afterWindow = new MockFilterChain();
        filter.doFilter(request("POST", "/api/auth/login", ip), new MockHttpServletResponse(), afterWindow);
        assertThat(afterWindow.getRequest()).isNotNull();
    }

    @Test
    void farkliIplerBirbirininKotasiniYemez() throws Exception {
        RateLimitFilter filter = newFilter(true);

        for (int i = 0; i < 2; i++) {
            MockFilterChain chain = new MockFilterChain();
            filter.doFilter(request("POST", "/api/auth/login", "10.0.0.1"), new MockHttpServletResponse(), chain);
            assertThat(chain.getRequest()).isNotNull();
        }

        MockFilterChain blocked = new MockFilterChain();
        MockHttpServletResponse res = new MockHttpServletResponse();
        filter.doFilter(request("POST", "/api/auth/login", "10.0.0.1"), res, blocked);
        assertThat(blocked.getRequest()).isNull();
        assertThat(res.getStatus()).isEqualTo(429);

        MockFilterChain other = new MockFilterChain();
        filter.doFilter(request("POST", "/api/auth/login", "10.0.0.2"), new MockHttpServletResponse(), other);
        assertThat(other.getRequest()).isNotNull();
    }

    @Test
    void yanlisMetotLoginKovasinaSayilmaz() throws Exception {
        RateLimitFilter filter = newFilter(true);
        String ip = "10.0.0.1";

        for (int i = 0; i < 5; i++) {
            MockFilterChain chain = new MockFilterChain();
            filter.doFilter(request("GET", "/api/auth/login", ip), new MockHttpServletResponse(), chain);
            assertThat(chain.getRequest()).isNotNull();
        }

        for (int i = 0; i < 2; i++) {
            MockFilterChain chain = new MockFilterChain();
            filter.doFilter(request("POST", "/api/auth/login", ip), new MockHttpServletResponse(), chain);
            assertThat(chain.getRequest()).isNotNull();
        }

        MockFilterChain blocked = new MockFilterChain();
        MockHttpServletResponse res = new MockHttpServletResponse();
        filter.doFilter(request("POST", "/api/auth/login", ip), res, blocked);
        assertThat(blocked.getRequest()).isNull();
        assertThat(res.getStatus()).isEqualTo(429);
    }

    @Test
    void registerVeJoinAyniKovayiPaylasir() throws Exception {
        RateLimitFilter filter = newFilter(true);
        String ip = "10.0.0.1";

        MockFilterChain first = new MockFilterChain();
        filter.doFilter(request("POST", "/api/auth/register-business", ip), new MockHttpServletResponse(), first);
        assertThat(first.getRequest()).isNotNull();

        MockFilterChain second = new MockFilterChain();
        MockHttpServletResponse res = new MockHttpServletResponse();
        filter.doFilter(request("POST", "/api/auth/join", ip), res, second);
        assertThat(second.getRequest()).isNull();
        assertThat(res.getStatus()).isEqualTo(429);
    }

    @Test
    void thumbsIstekleriPublicKovasinaSayilir() throws Exception {
        RateLimitFilter filter = newFilter(true);
        String ip = "10.0.0.1";

        for (int i = 0; i < 2; i++) {
            MockFilterChain chain = new MockFilterChain();
            filter.doFilter(request("GET", "/thumbs/x.jpg", ip), new MockHttpServletResponse(), chain);
            assertThat(chain.getRequest()).isNotNull();
        }

        MockFilterChain blocked = new MockFilterChain();
        MockHttpServletResponse res = new MockHttpServletResponse();
        filter.doFilter(request("GET", "/thumbs/x.jpg", ip), res, blocked);
        assertThat(blocked.getRequest()).isNull();
        assertThat(res.getStatus()).isEqualTo(429);
    }

    @Test
    void siniriOlmayanYolHicSinirlanmaz() throws Exception {
        RateLimitFilter filter = newFilter(true);
        String ip = "10.0.0.1";

        for (int i = 0; i < 20; i++) {
            MockFilterChain chain = new MockFilterChain();
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(request("GET", "/api/panel/appointments", ip), res, chain);
            assertThat(chain.getRequest()).isNotNull();
            assertThat(res.getStatus()).isEqualTo(200);
        }
    }

    @Test
    void enabledFalseIkenHicbirIstekSinirlanmaz() throws Exception {
        RateLimitFilter filter = newFilter(false);
        String ip = "10.0.0.1";

        for (int i = 0; i < 10; i++) {
            MockFilterChain chain = new MockFilterChain();
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(request("POST", "/api/auth/login", ip), res, chain);
            assertThat(chain.getRequest()).isNotNull();
            assertThat(res.getStatus()).isEqualTo(200);
        }
    }

    @Test
    void reddedilenIstekJsonGovdeVeMessageIcerir() throws Exception {
        RateLimitFilter filter = newFilter(true);
        String ip = "10.0.0.1";

        for (int i = 0; i < 2; i++) {
            filter.doFilter(request("POST", "/api/auth/login", ip), new MockHttpServletResponse(), new MockFilterChain());
        }

        MockHttpServletResponse res = new MockHttpServletResponse();
        filter.doFilter(request("POST", "/api/auth/login", ip), res, new MockFilterChain());
        assertThat(res.getStatus()).isEqualTo(429);
        assertThat(res.getContentType()).contains("application/json");

        JsonNode body = new ObjectMapper().readTree(res.getContentAsByteArray());
        assertThat(body.has("message")).isTrue();
        assertThat(body.get("message").asText()).isNotBlank();
    }
}
