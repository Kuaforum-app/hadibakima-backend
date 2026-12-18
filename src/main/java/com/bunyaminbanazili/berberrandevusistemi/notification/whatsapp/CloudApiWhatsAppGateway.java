package com.bunyaminbanazili.berberrandevusistemi.notification.whatsapp;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Meta Cloud API ile WhatsApp şablon mesajı gönderimi. */
@Component
public class CloudApiWhatsAppGateway implements WhatsAppGateway {

    private static final Logger log = LoggerFactory.getLogger(CloudApiWhatsAppGateway.class);

    private final WhatsAppProperties props;
    private final ObjectMapper json;
    private final HttpClient http;

    public CloudApiWhatsAppGateway(WhatsAppProperties props, ObjectMapper json) {
        this.props = props;
        this.json = json;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    @Override
    public Optional<String> send(WhatsAppTemplate t) {
        if (!props.active()) {
            return Optional.empty();
        }
        String recipient = recipient(t.to());
        if (recipient == null) {
            return Optional.empty();
        }
        return post(payload(recipient, t, props.lang()));
    }

    @Override
    public Optional<String> sendText(String to, String body) {
        if (!props.active()) {
            return Optional.empty();
        }
        if (body == null || body.isBlank()) {
            return Optional.empty();
        }
        String recipient = recipient(to);
        if (recipient == null) {
            return Optional.empty();
        }
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("messaging_product", "whatsapp");
        map.put("to", recipient);
        map.put("type", "text");
        Map<String, Object> text = new LinkedHashMap<>();
        text.put("preview_url", true);
        text.put("body", body);
        map.put("text", text);
        return post(map);
    }

    private Optional<String> post(Map<String, Object> body) {
        String url = "https://graph.facebook.com/" + props.version() + "/" + props.phoneNumberId() + "/messages";
        try {
            String jsonBody = json.writeValueAsString(body);
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(10))
                    .header("Authorization", "Bearer " + props.token())
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            int status = response.statusCode();
            if (status / 100 == 2) {
                var node = json.readTree(response.body());
                var messages = node.path("messages");
                if (messages.isArray() && messages.size() > 0) {
                    String id = messages.get(0).path("id").asText(null);
                    if (id != null && !id.isBlank()) {
                        return Optional.of(id);
                    }
                }
                return Optional.empty();
            } else {
                var errorNode = json.readTree(response.body()).path("error");
                String errorCode = errorNode.path("code").asText("unknown");
                String errorMessage = errorNode.path("message").asText("unknown");
                log.warn("WhatsApp HTTP {}: {} {}", status, errorCode, errorMessage);
                return Optional.empty();
            }
        } catch (Exception e) {
            log.warn("WhatsApp gönderim hatası: {}", e.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    /**
     * Normalize edilmiş telefonu Meta recipient formatına çevirir.
     * - null/boş -> null
     * - '+' ile başlıyorsa '+' atılır (8-15 rakam olmalı)
     * - 10 haneli ve '5' ile başlıyorsa "90" öneki eklenir (Türkiye)
     * - Diğer durumlarda null
     */
    static String recipient(String normalized) {
        if (normalized == null || normalized.isBlank()) {
            return null;
        }
        if (normalized.startsWith("+")) {
            String d = normalized.substring(1);
            return d.matches("\\d{8,15}") ? d : null;
        }
        if (normalized.matches("5\\d{9}")) {
            return "90" + normalized;
        }
        return null;
    }

    /**
     * Cloud API istek gövdesini oluşturur.
     * components her zaman yazılır (boş liste olabilir).
     */
    static Map<String, Object> payload(String recipient, WhatsAppTemplate t, String lang) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("messaging_product", "whatsapp");
        root.put("to", recipient);
        root.put("type", "template");

        Map<String, Object> template = new LinkedHashMap<>();
        template.put("name", t.name());
        template.put("language", Map.of("code", lang));

        List<Map<String, Object>> components = new ArrayList<>();

        // body parametreleri
        if (!t.bodyParams().isEmpty()) {
            List<Map<String, Object>> params = new ArrayList<>();
            for (String p : t.bodyParams()) {
                params.add(Map.of("type", "text", "text", p));
            }
            components.add(Map.of("type", "body", "parameters", params));
        }

        // quick_reply butonları
        for (int i = 0; i < t.quickReplyPayloads().size(); i++) {
            String p = t.quickReplyPayloads().get(i);
            components.add(Map.of(
                    "type", "button",
                    "sub_type", "quick_reply",
                    "index", String.valueOf(i),
                    "parameters", List.of(Map.of("type", "payload", "payload", p))
            ));
        }

        // url butonu (quick_reply'lerden sonra)
        if (t.urlButtonParam() != null) {
            int index = t.quickReplyPayloads().size();
            components.add(Map.of(
                    "type", "button",
                    "sub_type", "url",
                    "index", String.valueOf(index),
                    "parameters", List.of(Map.of("type", "text", "text", t.urlButtonParam()))
            ));
        }

        template.put("components", components);
        root.put("template", template);
        return root;
    }
}
