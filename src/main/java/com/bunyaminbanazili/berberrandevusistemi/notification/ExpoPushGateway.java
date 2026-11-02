package com.bunyaminbanazili.berberrandevusistemi.notification;

import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.*;

/**
 * Expo push servisi (https://exp.host). Uygulama Expo ile yapıldığı için Firebase anahtarını backend'de tutmaya gerek yok:
 * Android'de FCM, iOS'ta APNs teslimatını Expo yapar. Kimlik bilgileri EAS projesine bir kez yüklenir.
 */
@Component
public class ExpoPushGateway implements PushGateway {

    private static final Logger log = LoggerFactory.getLogger(ExpoPushGateway.class);
    private static final URI ENDPOINT = URI.create("https://exp.host/--/api/v2/push/send");
    private static final int CHUNK = 100;

    private final AppProperties props;
    private final ObjectMapper json;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    public ExpoPushGateway(AppProperties props, ObjectMapper json) {
        this.props = props;
        this.json = json;
    }

    @Override
    public Set<String> send(PushMessage message) {
        if (!props.pushEnabled() || message.tokens().isEmpty()) return Set.of();
        Set<String> invalid = new HashSet<>();
        List<String> tokens = message.tokens().stream().filter(ExpoPushGateway::looksValid).toList();
        for (int i = 0; i < tokens.size(); i += CHUNK) {
            List<String> chunk = tokens.subList(i, Math.min(tokens.size(), i + CHUNK));
            try {
                invalid.addAll(sendChunk(chunk, message));
            } catch (Exception e) {
                // Bildirim gönderilemedi diye randevu akışı bozulmamalı; sadece kaydet.
                log.warn("Bildirim gönderilemedi: {}", e.getMessage());
            }
        }
        return invalid;
    }

    private Set<String> sendChunk(List<String> chunk, PushMessage m) throws Exception {
        List<Map<String, Object>> payload = new ArrayList<>();
        for (String to : chunk) {
            Map<String, Object> msg = new LinkedHashMap<>();
            msg.put("to", to);
            msg.put("title", m.title());
            msg.put("body", m.body());
            msg.put("data", m.data());
            msg.put("sound", "default");
            msg.put("priority", "high");
            msg.put("channelId", "requests");
            payload.add(msg);
        }
        HttpRequest.Builder req = HttpRequest.newBuilder(ENDPOINT)
                .timeout(Duration.ofSeconds(10))
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(payload)));
        String accessToken = props.push().expoAccessToken();
        if (accessToken != null && !accessToken.isBlank()) req.header("Authorization", "Bearer " + accessToken);

        HttpResponse<String> res = http.send(req.build(), HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() / 100 != 2) {
            log.warn("Expo push HTTP {}: {}", res.statusCode(), res.body());
            return Set.of();
        }
        Set<String> invalid = new HashSet<>();
        JsonNode data = json.readTree(res.body()).path("data");
        for (int i = 0; i < data.size() && i < chunk.size(); i++) {
            JsonNode ticket = data.get(i);
            if ("error".equals(ticket.path("status").asText())) {
                String error = ticket.path("details").path("error").asText();
                if ("DeviceNotRegistered".equals(error)) invalid.add(chunk.get(i));
                else log.warn("Expo push hatası ({}): {}", error, ticket.path("message").asText());
            }
        }
        return invalid;
    }

    static boolean looksValid(String token) {
        return token != null && (token.startsWith("ExponentPushToken[") || token.startsWith("ExpoPushToken["));
    }
}
