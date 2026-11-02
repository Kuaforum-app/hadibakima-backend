package com.bunyaminbanazili.berberrandevusistemi.sms;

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
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Ayardaki sağlayıcıya göre gönderir:
 * - "netgsm": Netgsm REST v2 (https://api.netgsm.com.tr/sms/rest/v2/send, HTTP Basic). Bilgilendirme amaçlı
 *   (iysfilter=0): randevu onayı/hatırlatma ticari ileti değildir, İYS onayı gerekmez; mesajlara reklam eklenmez.
 * - diğer / boş: göndermez, sunucu günlüğüne yazar (geliştirme).
 */
@Component
public class ConfiguredSmsGateway implements SmsGateway {

    private static final Logger log = LoggerFactory.getLogger(ConfiguredSmsGateway.class);
    private static final URI NETGSM = URI.create("https://api.netgsm.com.tr/sms/rest/v2/send");

    private final AppProperties props;
    private final ObjectMapper json;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    public ConfiguredSmsGateway(AppProperties props, ObjectMapper json) {
        this.props = props;
        this.json = json;
    }

    @Override
    public boolean send(SmsMessage m) {
        AppProperties.Sms cfg = props.sms();
        if (cfg == null || !"netgsm".equalsIgnoreCase(cfg.provider())) {
            log.info("[SMS KAPALI — sağlayıcı yok] {} → {}", m.phone(), m.text());
            return true;
        }
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("msgheader", cfg.header());
            body.put("encoding", "TR");
            body.put("iysfilter", "0");
            body.put("messages", List.of(Map.of("msg", m.text(), "no", m.phone())));
            String auth = Base64.getEncoder().encodeToString(
                    (cfg.username() + ":" + cfg.password()).getBytes(StandardCharsets.UTF_8));
            HttpRequest req = HttpRequest.newBuilder(NETGSM)
                    .timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Basic " + auth)
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
                    .build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            JsonNode r = json.readTree(res.body());
            String code = r.path("code").asText();
            if (res.statusCode() / 100 == 2 && "00".equals(code)) return true;
            log.warn("SMS gönderilemedi ({}): HTTP {} kod {} {}", m.phone(), res.statusCode(), code, r.path("description").asText());
            return false;
        } catch (Exception e) {
            log.warn("SMS gönderilemedi ({}): {}", m.phone(), e.getMessage());
            return false;
        }
    }
}
