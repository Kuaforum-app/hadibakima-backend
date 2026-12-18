package com.bunyaminbanazili.berberrandevusistemi.notification.whatsapp;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

/**
 * Meta WhatsApp webhook adresi. GET: Meta kurulum doğrulaması. POST: olaylar; gövde X-Hub-Signature-256 (HMAC-SHA256, WHATSAPP_APP_SECRET) ile doğrulanır, tutmazsa 403.
 */
@RestController
@RequestMapping("/api/public/whatsapp/webhook")
public class WhatsAppWebhookController {

    private static final Logger log = LoggerFactory.getLogger(WhatsAppWebhookController.class);

    private final WhatsAppProperties props;
    private final WhatsAppWebhookService service;
    private final ObjectMapper json;

    public WhatsAppWebhookController(WhatsAppProperties props, WhatsAppWebhookService service, ObjectMapper json) {
        this.props = props;
        this.service = service;
        this.json = json;
    }

    @GetMapping
    public ResponseEntity<String> verify(@RequestParam(name = "hub.mode", required = false) String mode,
                                         @RequestParam(name = "hub.verify_token", required = false) String token,
                                         @RequestParam(name = "hub.challenge", required = false) String challenge) {
        String expected = props.verifyToken();
        if (expected != null && !expected.isBlank()
                && "subscribe".equals(mode)
                && token != null
                && MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), token.getBytes(StandardCharsets.UTF_8))) {
            return ResponseEntity.ok()
                    .contentType(MediaType.TEXT_PLAIN)
                    .body(challenge);
        }
        return ResponseEntity.status(403).build();
    }

    @PostMapping
    public ResponseEntity<Void> receive(@RequestBody byte[] body,
                                        @RequestHeader(name = "X-Hub-Signature-256", required = false) String signature) {
        if (!validSignature(body, signature, props.appSecret())) {
            return ResponseEntity.status(403).build();
        }
        try {
            service.handle(json.readTree(body));
        } catch (Exception e) {
            log.warn("WhatsApp webhook işlenemedi: {}", e.getClass().getSimpleName());
        }
        return ResponseEntity.ok().build();
    }

    static boolean validSignature(byte[] body, String header, String secret) {
        if (secret == null || secret.isBlank() || header == null || !header.startsWith("sha256=")) {
            return false;
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            String hex = HexFormat.of().formatHex(mac.doFinal(body == null ? new byte[0] : body));
            String expected = "sha256=" + hex;
            return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), header.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            return false;
        }
    }
}
