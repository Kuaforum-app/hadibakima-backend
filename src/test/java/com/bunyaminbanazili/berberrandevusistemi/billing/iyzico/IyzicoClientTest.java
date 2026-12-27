package com.bunyaminbanazili.berberrandevusistemi.billing.iyzico;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IyzicoClientTest {

    private HttpServer server;
    private String baseUrl;
    private final ObjectMapper json = new ObjectMapper();

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    private IyzicoProperties props(String base) {
        return new IyzicoProperties(true, "sandbox-anahtar", "sandbox-gizli", "3404590", base);
    }

    @Test
    void authorizationBeklenenDeger() {
        String actual = IyzicoSignature.authorization(
                "sandbox-anahtar", "sandbox-gizli", "123456789",
                "/v2/subscription/products", "{\"name\":\"Pro\"}");
        assertEquals("IYZWSv2 YXBpS2V5OnNhbmRib3gtYW5haHRhciZyYW5kb21LZXk6MTIzNDU2Nzg5JnNpZ25hdHVyZTpmZjlhMjY5YzQ5OWE5YmRmMjI1MjQwM2ExYWY1YTdiNmQwMGY4ZjE3MzhhM2NkOGI0YTgwZTJjYmQ5OTA2N2M3", actual);
    }

    @Test
    void govdesizGetImzasi() {
        String auth = IyzicoSignature.authorization(
                "sandbox-anahtar", "sandbox-gizli", "123456789",
                "/v2/subscription/subscriptions/abc", null);
        String encoded = auth.substring("IYZWSv2 ".length());
        String decoded = new String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8);
        assertTrue(decoded.contains("signature:88b60a079687e43a4e9093c7d5e389f45c9686d2c49c113fb136d9a10f6b675a"), decoded);
    }

    @Test
    void bildirimImzasiDogrulanir() {
        assertTrue(IyzicoSignature.validNotification(
                "3404590", "sandbox-gizli", "subscription.order.success",
                "sub-1", "ord-1", "cus-1",
                "22fdec37dc6f60d954305892dfbffdb02923bcc152109614c4a2655b5d8ccdad"));
        assertFalse(IyzicoSignature.validNotification(
                "3404590", "sandbox-gizli", "subscription.order.success",
                "sub-1", "ord-2", "cus-1",
                "22fdec37dc6f60d954305892dfbffdb02923bcc152109614c4a2655b5d8ccdad"));
        assertFalse(IyzicoSignature.validNotification(
                "3404590", "sandbox-gizli", "subscription.order.success",
                "sub-1", "ord-1", "cus-1", null));
        assertFalse(IyzicoSignature.validNotification(
                "3404590", "sandbox-gizli", "subscription.order.success",
                null, "ord-1", "cus-1",
                "22fdec37dc6f60d954305892dfbffdb02923bcc152109614c4a2655b5d8ccdad"));
    }

    @Test
    void gonderilenGovdeVeBaslikImzasiTutar() throws Exception {
        AtomicReference<String> capturedBody = new AtomicReference<>();
        AtomicReference<String> capturedAuth = new AtomicReference<>();
        AtomicReference<String> capturedRnd = new AtomicReference<>();
        server.createContext("/v2/subscription/checkoutform/initialize", exchange -> {
            capturedBody.set(readBody(exchange));
            capturedAuth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            capturedRnd.set(exchange.getRequestHeaders().getFirst("x-iyzi-rnd"));
            respond(exchange, 200, "{\"status\":\"success\",\"token\":\"tok\",\"checkoutFormContent\":\"<form/>\",\"tokenExpireTime\":123}");
        });
        IyzicoClient client = new IyzicoClient(props(baseUrl), json);
        IyzicoClient.Customer customer = new IyzicoClient.Customer(
                "Ayşe", "Yılmaz", "ayse@example.com", "+905551112233",
                "11111111111", "Adres", "Ayşe Yılmaz", "İstanbul");
        IyzicoClient.CheckoutForm form = client.initializeCheckout(
                "plan-1", customer, "https://cb.example.com", "conv-1", false);
        assertEquals("tok", form.token());
        assertEquals("<form/>", form.content());
        assertEquals(123L, form.expireSeconds());

        String body = capturedBody.get();
        String auth = capturedAuth.get();
        String rnd = capturedRnd.get();
        assertNotNull(body);
        assertNotNull(auth);
        assertNotNull(rnd);
        String expected = IyzicoSignature.authorization(
                "sandbox-anahtar", "sandbox-gizli", rnd,
                "/v2/subscription/checkoutform/initialize", body);
        assertEquals(expected, auth);
        assertTrue(body.contains("Ayşe"));
        assertTrue(body.contains("\"subscriptionInitialStatus\":\"PENDING\""), body);
    }

    @Test
    void activateYoluPostAlir() throws Exception {
        AtomicReference<String> capturedMethod = new AtomicReference<>();
        server.createContext("/v2/subscription/subscriptions/abc/activate", exchange -> {
            capturedMethod.set(exchange.getRequestMethod());
            respond(exchange, 200, "{\"status\":\"success\"}");
        });
        IyzicoClient client = new IyzicoClient(props(baseUrl), json);
        client.activate("abc");
        assertEquals("POST", capturedMethod.get());
    }

    @Test
    void basarisizYanitErrorCodeVeUncertainFalse() {
        server.createContext("/v2/subscription/subscriptions/abc/cancel", exchange ->
                respond(exchange, 200, "{\"status\":\"failure\",\"errorCode\":\"10001\",\"errorMessage\":\"hata\"}"));
        IyzicoClient client = new IyzicoClient(props(baseUrl), json);
        IyzicoException ex = assertThrows(IyzicoException.class, () -> client.cancel("abc"));
        assertEquals("10001", ex.errorCode());
        assertFalse(ex.uncertain());
    }

    @Test
    void http500UncertainTrue() {
        server.createContext("/v2/subscription/subscriptions/abc/cancel", exchange ->
                respond(exchange, 500, "{\"errorCode\":\"500\",\"errorMessage\":\"sunucu\"}"));
        IyzicoClient client = new IyzicoClient(props(baseUrl), json);
        IyzicoException ex = assertThrows(IyzicoException.class, () -> client.cancel("abc"));
        assertTrue(ex.uncertain());
        assertEquals(500, ex.httpStatus());
    }

    @Test
    void okunamayanBasariliYanitBelirsizSayilir() {
        server.createContext("/v2/subscription/operation/retry", exchange -> respond(exchange, 200, "<html>"));
        IyzicoClient client = new IyzicoClient(props(baseUrl), json);
        IyzicoException ex = assertThrows(IyzicoException.class, () -> client.retry("ord-1"));
        assertTrue(ex.uncertain());
    }

    @Test
    void kapaliPortAgHatasi() throws Exception {
        int port;
        try (ServerSocket s = new ServerSocket(0)) {
            port = s.getLocalPort();
        }
        IyzicoClient client = new IyzicoClient(props("http://127.0.0.1:" + port), json);
        IyzicoException ex = assertThrows(IyzicoException.class, () -> client.cancel("abc"));
        assertEquals(0, ex.httpStatus());
        assertTrue(ex.uncertain());
    }

    @Test
    void getIkiSiparisliYanitOkunur() {
        String response = "{\"status\":\"success\",\"data\":{\"items\":[{"
                + "\"referenceCode\":\"sub-1\","
                + "\"customerReferenceCode\":\"cus-1\","
                + "\"pricingPlanReferenceCode\":\"plan-1\","
                + "\"subscriptionStatus\":\"ACTIVE\","
                + "\"orders\":["
                + "{\"referenceCode\":\"ord-1\",\"price\":\"99.90\",\"currencyCode\":\"TRY\","
                + "\"startPeriod\":1700000000000,\"endPeriod\":1702592000000,\"orderStatus\":\"SUCCESS\"},"
                + "{\"referenceCode\":\"ord-2\",\"price\":\"49.50\",\"currencyCode\":\"TRY\","
                + "\"startPeriod\":1702592000000,\"endPeriod\":1705184000000,\"orderStatus\":\"SUCCESS\"}"
                + "]}]}}";
        server.createContext("/v2/subscription/subscriptions/sub-1", exchange ->
                respond(exchange, 200, response));
        IyzicoClient client = new IyzicoClient(props(baseUrl), json);
        IyzicoClient.Subscription sub = client.get("sub-1");
        assertEquals("sub-1", sub.referenceCode());
        assertEquals("cus-1", sub.customerReferenceCode());
        assertEquals("plan-1", sub.pricingPlanReferenceCode());
        assertEquals("ACTIVE", sub.status());
        assertEquals(2, sub.orders().size());
        assertEquals("ord-1", sub.orders().get(0).referenceCode());
        assertEquals(new BigDecimal("99.90"), sub.orders().get(0).price());
        assertEquals("TRY", sub.orders().get(0).currencyCode());
        assertNotNull(sub.orders().get(0).startPeriod());
        assertNotNull(sub.orders().get(0).endPeriod());
        assertEquals("SUCCESS", sub.orders().get(0).status());
    }

    /** Sandbox'ın 27 Aralık 2026'daki gerçek yanıtı: belgedeki "items" listesi yok, abonelik doğrudan "data" içinde. */
    @Test
    void getListesizYanitOkunur() {
        server.createContext("/v2/subscription/subscriptions/sub-2", exchange -> respond(exchange, 200,
                "{\"status\":\"success\",\"data\":{\"referenceCode\":\"sub-2\",\"customerReferenceCode\":\"cus-2\","
                        + "\"pricingPlanReferenceCode\":\"plan-2\",\"subscriptionStatus\":\"PENDING\",\"orders\":[]}}"));
        IyzicoClient.Subscription sub = new IyzicoClient(props(baseUrl), json).get("sub-2");
        assertEquals("sub-2", sub.referenceCode());
        assertEquals("PENDING", sub.status());
        assertTrue(sub.orders().isEmpty());
    }

    @Test
    void getWaitingDonemdeSonDenemeFailedIseFailedSayilir() {
        String response = "{\"status\":\"success\",\"data\":{"
                + "\"referenceCode\":\"sub-3\",\"customerReferenceCode\":\"cus-3\","
                + "\"pricingPlanReferenceCode\":\"plan-3\",\"subscriptionStatus\":\"UNPAID\","
                + "\"orders\":["
                + "{\"referenceCode\":\"ord-1\",\"price\":\"1.4\",\"currencyCode\":\"TRY\","
                + "\"startPeriod\":1753190013089,\"endPeriod\":1753193613089,\"orderStatus\":\"WAITING\","
                + "\"paymentAttempts\":["
                + "{\"createdDate\":200,\"paymentStatus\":\"FAILED\"},"
                + "{\"createdDate\":100,\"paymentStatus\":\"SUCCESS\"}]},"
                + "{\"referenceCode\":\"ord-2\",\"price\":\"1.4\",\"currencyCode\":\"TRY\","
                + "\"startPeriod\":1753193613089,\"endPeriod\":1753197213089,\"orderStatus\":\"WAITING\","
                + "\"paymentAttempts\":[]}"
                + "]}}";
        server.createContext("/v2/subscription/subscriptions/sub-3", exchange ->
                respond(exchange, 200, response));
        IyzicoClient.Subscription sub = new IyzicoClient(props(baseUrl), json).get("sub-3");
        assertEquals("FAILED", sub.orders().get(0).status());
        assertEquals("WAITING", sub.orders().get(1).status());
    }

    @Test
    void getWaitingDonemdeSonDenemeSuccessIseWaitingKalir() {
        String response = "{\"status\":\"success\",\"data\":{"
                + "\"referenceCode\":\"sub-4\",\"customerReferenceCode\":\"cus-4\","
                + "\"pricingPlanReferenceCode\":\"plan-4\",\"subscriptionStatus\":\"ACTIVE\","
                + "\"orders\":["
                + "{\"referenceCode\":\"ord-1\",\"price\":\"1.4\",\"currencyCode\":\"TRY\","
                + "\"startPeriod\":1753190013089,\"endPeriod\":1753193613089,\"orderStatus\":\"WAITING\","
                + "\"paymentAttempts\":["
                + "{\"createdDate\":100,\"paymentStatus\":\"FAILED\"},"
                + "{\"createdDate\":200,\"paymentStatus\":\"SUCCESS\"}]}"
                + "]}}";
        server.createContext("/v2/subscription/subscriptions/sub-4", exchange ->
                respond(exchange, 200, response));
        IyzicoClient.Subscription sub = new IyzicoClient(props(baseUrl), json).get("sub-4");
        assertEquals("WAITING", sub.orders().get(0).status());
    }

    @Test
    void getAboneliksizYanitHataVerir() {
        server.createContext("/v2/subscription/subscriptions/", exchange -> {
            boolean list = exchange.getRequestURI().getPath().endsWith("bos-liste");
            respond(exchange, 200, "{\"status\":\"success\",\"data\":" + (list ? "{\"items\":[]}" : "{}") + "}");
        });
        IyzicoClient client = new IyzicoClient(props(baseUrl), json);
        assertThrows(IyzicoException.class, () -> client.get("bos-liste"));
        assertThrows(IyzicoException.class, () -> client.get("bos-veri"));
    }

    @Test
    void gecersizYolParcasiReddedilir() {
        IyzicoClient client = new IyzicoClient(props(baseUrl), json);
        assertThrows(IllegalArgumentException.class, () -> client.get("../x"));
    }

    @Test
    void kapaliykenIllegalState() {
        IyzicoProperties disabled = new IyzicoProperties(false, "a", "b", "c", baseUrl);
        IyzicoClient client = new IyzicoClient(disabled, json);
        assertThrows(IllegalStateException.class, () -> client.get("abc"));
    }

    private static String readBody(HttpExchange exchange) throws IOException {
        return new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }
}
