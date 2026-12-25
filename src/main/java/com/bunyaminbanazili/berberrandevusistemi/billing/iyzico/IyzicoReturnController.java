package com.bunyaminbanazili.berberrandevusistemi.billing.iyzico;

import com.bunyaminbanazili.berberrandevusistemi.billing.CardSubscriptionService;
import com.bunyaminbanazili.berberrandevusistemi.config.AppProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

/**
 * iyzico dönüş ve bildirim adresleri. Dönüş: tarayıcıyı sonuç sayfasına yönlendirir.
 * Bildirim: imza doğrulanır, tutmazsa 403.
 */
@RestController
@RequestMapping("/api/public/iyzico")
public class IyzicoReturnController {

    private static final Logger log = LoggerFactory.getLogger(IyzicoReturnController.class);

    private final CardSubscriptionService service;
    private final IyzicoProperties props;
    private final AppProperties appProps;
    private final ObjectMapper json;

    public IyzicoReturnController(CardSubscriptionService service, IyzicoProperties props,
                                  AppProperties appProps, ObjectMapper json) {
        this.service = service;
        this.props = props;
        this.appProps = appProps;
        this.json = json;
    }

    @PostMapping("/callback")
    public ResponseEntity<Void> callback(@RequestParam(name = "token", required = false) String token) {
        String result = service.handleReturn(token);
        String location = appProps.publicBaseUrl() + "/abonelik?sonuc=" + result;
        return ResponseEntity.status(HttpStatus.SEE_OTHER)
                .header(HttpHeaders.LOCATION, URI.create(location).toString())
                .build();
    }

    @PostMapping("/webhook")
    public ResponseEntity<Void> webhook(
            @RequestBody(required = false) byte[] body,
            @RequestHeader(name = "X-IYZ-SIGNATURE-V3", required = false) String signature) {
        if (!props.active()) {
            return ResponseEntity.status(403).build();
        }
        JsonNode root;
        try {
            root = body == null || body.length == 0 ? json.createObjectNode() : json.readTree(body);
        } catch (Exception e) {
            return ResponseEntity.status(403).build();
        }
        String eventType = text(root, "iyziEventType");
        String subscriptionRef = text(root, "subscriptionReferenceCode");
        String orderRef = text(root, "orderReferenceCode");
        String customerRef = text(root, "customerReferenceCode");
        if (!IyzicoSignature.validNotification(props.merchantId(), props.secretKey(),
                eventType, subscriptionRef, orderRef, customerRef, signature)) {
            log.warn("iyzico bildiriminin imzası eksik ya da yanlış");
            return ResponseEntity.status(403).build();
        }
        service.handleNotification(subscriptionRef);
        return ResponseEntity.ok().build();
    }

    private static String text(JsonNode node, String field) {
        JsonNode v = node.path(field);
        return v.isMissingNode() || v.isNull() ? null : v.asText();
    }
}
