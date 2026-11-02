package com.bunyaminbanazili.berberrandevusistemi;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Uygulama açıkken anlık güncelleme (/api/panel/ws): gerçek sunucu portunda, gerçek WebSocket bağlantısıyla.
 * Kural: sahip işletmedeki her olayı, çalışan sadece kendi randevularının olayını alır.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(locations = "classpath:application.properties")
class LiveSocketTest {

    static final ZoneId TR = ZoneId.of("Europe/Istanbul");

    @TestConfiguration
    static class FixedClock {
        @Bean
        @Primary
        Clock testClock() {
            return Clock.fixed(LocalDateTime.of(2026, 11, 4, 8, 0).atZone(TR).toInstant(), TR);
        }
    }

    @LocalServerPort
    int port;

    @Autowired
    ObjectMapper json;

    final HttpClient http = HttpClient.newHttpClient();
    final Map<String, Long> service = new HashMap<>();
    Long ahmetId;
    Long mehmetId;

    @BeforeEach
    void loadIds() throws Exception {
        JsonNode b = json.readTree(call("GET", "/api/public/businesses/usta-berber", null, null).body());
        b.get("services").forEach(s -> service.put(s.get("name").asText(), s.get("id").asLong()));
        for (JsonNode s : b.get("staff")) {
            if (s.get("fullName").asText().startsWith("Ahmet")) ahmetId = s.get("id").asLong();
            else mehmetId = s.get("id").asLong();
        }
    }

    @Test
    void connectionNeedsLogin() {
        assertThatThrownBy(() -> connect(null)).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> connect("gecersiz-token")).isInstanceOf(Exception.class);
    }

    @Test
    void ownerSeesEverythingStaffOnlyTheirOwn() throws Exception {
        Inbox owner = connect(login("owner@demo.com"));
        String mehmetToken = login("mehmet@demo.com");
        Inbox mehmet = connect(mehmetToken);
        assertThat(owner.next().get("type").asText()).isEqualTo("HELLO");
        assertThat(mehmet.next().get("type").asText()).isEqualTo("HELLO");

        // Ahmet'e (sahip) gelen istek: sahip anında görür, Mehmet hiçbir şey almaz
        book(ahmetId, "2026-11-26T10:00:00", "05327771001");
        JsonNode e1 = owner.next();
        assertThat(e1.get("type").asText()).isEqualTo("REQUEST");
        assertThat(e1.get("title").asText()).isEqualTo("Yeni randevu isteği");
        assertThat(e1.get("body").asText()).contains("Canlı Müşteri");
        assertThat(mehmet.none()).isTrue();

        // Mehmet'e gelen istek: ikisi de alır
        JsonNode created = json.readTree(book(mehmetId, "2026-11-26T11:00:00", "05327771002").body());
        assertThat(mehmet.next().get("type").asText()).isEqualTo("REQUEST");
        assertThat(owner.next().get("type").asText()).isEqualTo("REQUEST");

        // Mehmet onaylar: sahibin ekranı sessizce tazelenir (bildirim metni yok)
        long id = json.readTree(call("GET", "/api/panel/appointments?from=2026-11-26", mehmetToken, null).body())
                .get(0).get("id").asLong();
        assertThat(created.get("manageToken")).isNotNull();
        HttpResponse<String> ok = call("PATCH", "/api/panel/appointments/" + id + "/approve", mehmetToken,
                "{\"durationMinutes\":30}");
        assertThat(ok.statusCode()).isEqualTo(200);
        JsonNode changed = owner.next();
        assertThat(changed.get("type").asText()).isEqualTo("CHANGED");
        assertThat(changed.has("title")).isFalse();
        assertThat(mehmet.next().get("type").asText()).isEqualTo("CHANGED");

        owner.close();
        mehmet.close();
    }

    // ------------------------------------------------------------------ yardımcılar

    /** Bir bağlantıya gelen mesajlar. */
    static class Inbox extends TextWebSocketHandler {
        final BlockingQueue<String> messages = new LinkedBlockingQueue<>();
        final ObjectMapper json;
        WebSocketSession session;

        Inbox(ObjectMapper json) {
            this.json = json;
        }

        @Override
        protected void handleTextMessage(WebSocketSession s, TextMessage message) {
            messages.add(message.getPayload());
        }

        JsonNode next() throws Exception {
            String m = messages.poll(5, TimeUnit.SECONDS);
            assertThat(m).as("anlık mesaj bekleniyordu").isNotNull();
            return json.readTree(m);
        }

        boolean none() throws InterruptedException {
            return messages.poll(700, TimeUnit.MILLISECONDS) == null;
        }

        void close() throws Exception {
            session.close();
        }
    }

    private Inbox connect(String token) throws Exception {
        Inbox inbox = new Inbox(json);
        WebSocketHttpHeaders headers = new WebSocketHttpHeaders();
        if (token != null) headers.add("Authorization", "Bearer " + token);
        inbox.session = new StandardWebSocketClient()
                .execute(inbox, headers, URI.create("ws://localhost:" + port + "/api/panel/ws"))
                .get(5, TimeUnit.SECONDS);
        return inbox;
    }

    private HttpResponse<String> book(Long staffId, String start, String phone) throws Exception {
        String body = "{\"staffId\":" + staffId + ",\"serviceIds\":[" + service.get("Saç Kesimi") + "],\"startTime\":\""
                + start + "\",\"customerName\":\"Canlı Müşteri\",\"customerPhone\":\"" + phone + "\"}";
        HttpResponse<String> r = call("POST", "/api/public/businesses/usta-berber/appointments", null, body);
        assertThat(r.statusCode()).as(r.body()).isEqualTo(201);
        return r;
    }

    private String login(String email) throws Exception {
        HttpResponse<String> r = call("POST", "/api/auth/login", null,
                "{\"email\":\"" + email + "\",\"password\":\"123456\"}");
        assertThat(r.statusCode()).as(r.body()).isEqualTo(200);
        return json.readTree(r.body()).get("accessToken").asText();
    }

    private HttpResponse<String> call(String method, String path, String token, String body) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        if (token != null) b.header("Authorization", "Bearer " + token);
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }
}
