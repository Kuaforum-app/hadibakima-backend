package com.bunyaminbanazili.berberrandevusistemi.billing.iyzico;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** iyzico Abonelik API istemcisi. */
@Component
public class IyzicoClient {

    private static final Logger log = LoggerFactory.getLogger(IyzicoClient.class);

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String COUNTRY = "Turkey";

    private final IyzicoProperties props;
    private final ObjectMapper json;
    private final HttpClient http;

    public IyzicoClient(IyzicoProperties props, ObjectMapper json) {
        this.props = props;
        this.json = json;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    /**
     * Kart formunu başlatır. {@code startNow} false ise iyzico yalnız kartı doğrular (1 TL çekilip iade edilir),
     * para {@code activate} çağrılınca çekilir.
     */
    public CheckoutForm initializeCheckout(String planRef, Customer c, String callbackUrl, String conversationId, boolean startNow) {
        requireActive();
        Map<String, Object> billingAddress = new LinkedHashMap<>();
        billingAddress.put("address", c.address());
        billingAddress.put("contactName", c.contactName());
        billingAddress.put("city", c.city());
        billingAddress.put("country", COUNTRY);

        Map<String, Object> customer = new LinkedHashMap<>();
        customer.put("name", c.name());
        customer.put("surname", c.surname());
        customer.put("email", c.email());
        customer.put("gsmNumber", c.gsmNumber());
        customer.put("identityNumber", c.identityNumber());
        customer.put("billingAddress", billingAddress);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("locale", "tr");
        body.put("conversationId", conversationId);
        body.put("callbackUrl", callbackUrl);
        body.put("pricingPlanReferenceCode", planRef);
        body.put("subscriptionInitialStatus", startNow ? "ACTIVE" : "PENDING");
        body.put("customer", customer);

        JsonNode root = send("POST", "/v2/subscription/checkoutform/initialize", body);
        return new CheckoutForm(
                text(root, "token"),
                text(root, "checkoutFormContent"),
                root.path("tokenExpireTime").isMissingNode() || root.path("tokenExpireTime").isNull()
                        ? null : root.path("tokenExpireTime").asLong());
    }

    public SubscriptionRef checkoutResult(String token) {
        requireActive();
        String safeToken = safeSegment(token);
        JsonNode root = send("GET", "/v2/subscription/checkoutform/" + safeToken, null);
        return subscriptionRef(root.path("data"));
    }

    public Subscription get(String ref) {
        requireActive();
        String safeRef = safeSegment(ref);
        JsonNode root = send("GET", "/v2/subscription/subscriptions/" + safeRef, null);
        // Belgede abonelik "items" listesinde, gerçek yanıtta (sandbox, 27 Aralık 2026) doğrudan "data" içinde.
        JsonNode data = root.path("data");
        JsonNode item = data.has("items") ? data.path("items").path(0) : data;
        if (text(item, "referenceCode") == null) {
            throw new IyzicoException("Abonelik bulunamadı", null, 200, false);
        }
        List<Order> orders = new ArrayList<>();
        JsonNode ordersNode = item.path("orders");
        if (ordersNode.isArray()) {
            for (JsonNode o : ordersNode) {
                orders.add(new Order(
                        text(o, "referenceCode"),
                        decimal(o, "price"),
                        text(o, "currencyCode"),
                        instant(o, "startPeriod"),
                        instant(o, "endPeriod"),
                        orderStatus(o)));
            }
        }
        return new Subscription(
                text(item, "referenceCode"),
                text(item, "customerReferenceCode"),
                text(item, "pricingPlanReferenceCode"),
                text(item, "subscriptionStatus"),
                orders);
    }

    /**
     * Plan fiyatı iyzico'da sonradan değiştirilemez; aboneliğin kendi planından okunan tutar çekilecek tutardır.
     */
    public BigDecimal planPrice(String planRef) {
        requireActive();
        String safePlan = safeSegment(planRef);
        JsonNode root = send("GET", "/v2/subscription/pricing-plans/" + safePlan, null);
        JsonNode data = root.path("data");
        BigDecimal price = decimal(data, "price");
        String currency = text(data, "currencyCode");
        if (!"TRY".equals(currency) || price == null || price.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IyzicoException("Plan fiyatı okunamadı", null, 200, false);
        }
        return price;
    }

    public void activate(String ref) {
        requireActive();
        String safeRef = safeSegment(ref);
        send("POST", "/v2/subscription/subscriptions/" + safeRef + "/activate", Map.of());
    }

    public void cancel(String ref) {
        requireActive();
        String safeRef = safeSegment(ref);
        send("POST", "/v2/subscription/subscriptions/" + safeRef + "/cancel", Map.of());
    }

    public SubscriptionRef upgrade(String ref, String newPlanRef) {
        requireActive();
        String safeRef = safeSegment(ref);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("upgradePeriod", "NEXT_PERIOD");
        body.put("newPricingPlanReferenceCode", newPlanRef);
        body.put("useTrial", false);
        body.put("resetRecurrenceCount", false);
        JsonNode root = send("POST", "/v2/subscription/subscriptions/" + safeRef + "/upgrade", body);
        return subscriptionRef(root.path("data"));
    }

    public void retry(String orderRef) {
        requireActive();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("referenceCode", orderRef);
        send("POST", "/v2/subscription/operation/retry", body);
    }

    public CheckoutForm initializeCardUpdate(String customerRef, String subscriptionRef, String callbackUrl) {
        requireActive();
        String safeCustomer = safeSegment(customerRef);
        String safeSub = safeSegment(subscriptionRef);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("locale", "tr");
        body.put("callbackUrl", callbackUrl);
        body.put("customerReferenceCode", safeCustomer);
        body.put("subscriptionReferenceCode", safeSub);
        JsonNode root = send("POST", "/v2/subscription/card-update/checkoutform/initialize", body);
        return new CheckoutForm(
                text(root, "token"),
                text(root, "checkoutFormContent"),
                root.path("tokenExpireTime").isMissingNode() || root.path("tokenExpireTime").isNull()
                        ? null : root.path("tokenExpireTime").asLong());
    }

    private void requireActive() {
        if (!props.active()) {
            throw new IllegalStateException("iyzico istemcisi aktif değil");
        }
    }

    private static String safeSegment(String value) {
        if (value == null || !value.matches("[A-Za-z0-9-]+")) {
            throw new IllegalArgumentException("Geçersiz yol parçası");
        }
        return value;
    }

    private JsonNode send(String method, String path, Map<String, Object> body) {
        String bodyString;
        try {
            bodyString = body == null ? null : json.writeValueAsString(body);
        } catch (Exception e) {
            throw new IyzicoException("İstek gövdesi hazırlanamadı", null, 0, false, e);
        }
        String randomKey = System.currentTimeMillis() + String.format("%09d", RANDOM.nextInt(1_000_000_000));
        String authorization = IyzicoSignature.authorization(
                props.apiKey(), props.secretKey(), randomKey, path, bodyString);
        String url = props.baseUrl().replaceAll("/+$", "") + path;
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(20))
                .header("Authorization", authorization)
                .header("x-iyzi-rnd", randomKey)
                .header("Content-Type", "application/json");
        if ("GET".equals(method)) {
            builder.GET();
        } else {
            builder.POST(HttpRequest.BodyPublishers.ofString(bodyString == null ? "" : bodyString));
        }
        HttpResponse<String> response;
        try {
            response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        } catch (HttpTimeoutException e) {
            log.warn("iyzico zaman aşımı: {}", path);
            throw new IyzicoException("iyzico zaman aşımı", null, 0, true, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IyzicoException("iyzico isteği kesildi", null, 0, true, e);
        } catch (Exception e) {
            log.warn("iyzico ağ hatası: {} {}", path, e.getClass().getSimpleName());
            throw new IyzicoException("iyzico ağ hatası", null, 0, true, e);
        }
        int status = response.statusCode();
        JsonNode root;
        try {
            root = response.body() == null || response.body().isBlank()
                    ? json.createObjectNode() : json.readTree(response.body());
        } catch (Exception e) {
            root = json.createObjectNode();
        }
        if (status / 100 == 2) {
            String apiStatus = root.path("status").asText(null);
            if (!"success".equals(apiStatus)) {
                // Durumu okunamayan 2xx: işlem yapılmış olabilir, belirsiz sayılır.
                String errorCode = root.path("errorCode").asText(null);
                String errorMessage = root.path("errorMessage").asText("iyzico hatası");
                log.warn("iyzico başarısız yanıt: {} {}", errorCode, errorMessage);
                throw new IyzicoException("iyzico isteği başarısız: " + errorMessage, errorCode, status, apiStatus == null);
            }
            return root;
        }
        String errorCode = root.path("errorCode").asText(null);
        String errorMessage = root.path("errorMessage").asText("iyzico HTTP " + status);
        boolean uncertain = status >= 500;
        log.warn("iyzico HTTP {}: {} {}", status, errorCode, errorMessage);
        throw new IyzicoException("iyzico HTTP " + status + ": " + errorMessage, errorCode, status, uncertain);
    }

    private SubscriptionRef subscriptionRef(JsonNode data) {
        return new SubscriptionRef(
                text(data, "referenceCode"),
                text(data, "parentReferenceCode"),
                text(data, "customerReferenceCode"),
                text(data, "pricingPlanReferenceCode"),
                text(data, "subscriptionStatus"));
    }

    private static String text(JsonNode node, String field) {
        JsonNode v = node.path(field);
        return v.isMissingNode() || v.isNull() ? null : v.asText();
    }

    private static BigDecimal decimal(JsonNode node, String field) {
        JsonNode v = node.path(field);
        if (v.isMissingNode() || v.isNull()) {
            return null;
        }
        try {
            return new BigDecimal(v.asText());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Instant instant(JsonNode node, String field) {
        JsonNode v = node.path(field);
        if (v.isMissingNode() || v.isNull()) {
            return null;
        }
        long ms = v.asLong();
        return ms <= 0 ? null : Instant.ofEpochMilli(ms);
    }

    /** WAITING dönemde son ödeme denemesi FAILED ise dönemi FAILED sayar. */
    private static String orderStatus(JsonNode order) {
        String status = text(order, "orderStatus");
        if (!"WAITING".equals(status)) return status;
        JsonNode attempts = order.path("paymentAttempts");
        if (!attempts.isArray() || attempts.size() == 0) return status;
        JsonNode latest = null;
        long latestCreated = Long.MIN_VALUE;
        for (JsonNode a : attempts) {
            long created = a.path("createdDate").asLong(Long.MIN_VALUE);
            if (latest == null || created > latestCreated) {
                latest = a;
                latestCreated = created;
            }
        }
        return latest != null && "FAILED".equals(text(latest, "paymentStatus")) ? "FAILED" : status;
    }

    public record CheckoutForm(String token, String content, Long expireSeconds) {
    }

    public record SubscriptionRef(String referenceCode, String parentReferenceCode,
                                  String customerReferenceCode, String pricingPlanReferenceCode,
                                  String status) {
    }

    public record Subscription(String referenceCode, String customerReferenceCode,
                               String pricingPlanReferenceCode, String status, List<Order> orders) {
    }

    public record Order(String referenceCode, BigDecimal price, String currencyCode,
                        Instant startPeriod, Instant endPeriod, String status) {
    }

    public record Customer(String name, String surname, String email, String gsmNumber,
                           String identityNumber, String address, String contactName, String city) {

        @Override
        public String toString() {
            return "Customer[***]";
        }
    }
}
