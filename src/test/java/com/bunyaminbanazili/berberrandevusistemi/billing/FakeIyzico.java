package com.bunyaminbanazili.berberrandevusistemi.billing;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/** Bellek içi sahte iyzico: abonelik, form ve dönem akışını taklit eder. */
public final class FakeIyzico {

    private static final ZoneId ZONE = ZoneId.of("Europe/Istanbul");
    private static final ObjectMapper JSON = new ObjectMapper();

    private final TestClock clock;
    private final HttpServer server;
    private final AtomicInteger formSeq = new AtomicInteger();
    private final AtomicInteger cardSeq = new AtomicInteger();
    private final AtomicInteger subSeq = new AtomicInteger();
    private final AtomicInteger cusSeq = new AtomicInteger();
    private final AtomicInteger ordSeq = new AtomicInteger();

    public volatile boolean cardWorks = true;
    public volatile boolean down = false;
    public volatile boolean activateFailsAfterCharge = false;
    public volatile boolean resultLater = false;
    public volatile boolean cancelRejected = false;
    public volatile boolean failedStaysWaiting = false;

    public final List<String> calls = new CopyOnWriteArrayList<>();

    private final Map<String, Form> forms = new LinkedHashMap<>();
    private final Map<String, Subscription> subs = new LinkedHashMap<>();
    private JsonNode lastInitBody;

    private static final class Form {
        String token;
        String planCode;
        boolean startActive;
        boolean filled;
        String subscriptionCode;
    }

    private static final class Subscription {
        String code;
        String customerCode;
        String planCode;
        String status;
        final List<Order> orders = new ArrayList<>();
    }

    private static final class Order {
        String code;
        String price;
        Instant startPeriod;
        Instant endPeriod;
        String status;
    }

    public FakeIyzico(TestClock clock) {
        this.clock = clock;
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        server.setExecutor(Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "fake-iyzico");
            t.setDaemon(true);
            return t;
        }));
        server.createContext("/", this::handle);
        server.start();
    }

    public String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    public long count(String call) {
        return calls.stream().filter(call::equals).count();
    }

    public synchronized JsonNode lastInit() {
        return lastInitBody;
    }

    public synchronized String status(String ref) {
        Subscription s = subs.get(ref);
        return s == null ? null : s.status;
    }

    public synchronized List<String> orderRefs(String ref) {
        Subscription s = subs.get(ref);
        if (s == null) return List.of();
        return s.orders.stream().map(o -> o.code).toList();
    }

    public synchronized String fill(String formToken) {
        Form f = forms.get(formToken);
        if (f == null) throw new IllegalArgumentException("form yok: " + formToken);
        f.filled = true;
        Subscription s = new Subscription();
        s.code = "sub-" + subSeq.incrementAndGet();
        s.customerCode = "cus-" + cusSeq.incrementAndGet();
        s.planCode = f.planCode;
        s.status = f.startActive ? "ACTIVE" : "PENDING";
        subs.put(s.code, s);
        f.subscriptionCode = s.code;
        if (f.startActive) {
            addPeriod(s);
        }
        return s.code;
    }

    public synchronized void renew(String ref) {
        Subscription s = subs.get(ref);
        if (s == null) throw new IllegalArgumentException("abonelik yok: " + ref);
        addPeriod(s);
    }

    private void addPeriod(Subscription s) {
        Order o = new Order();
        o.code = "ord-" + ordSeq.incrementAndGet();
        o.price = priceOf(s.planCode);
        LocalDateTime start = LocalDateTime.ofInstant(clock.instant(), ZONE);
        LocalDateTime end = s.planCode.endsWith("yillik") ? start.plusYears(1) : start.plusMonths(1);
        o.startPeriod = start.atZone(ZONE).toInstant();
        o.endPeriod = end.atZone(ZONE).toInstant();
        if (resultLater) {
            o.status = "WAITING";
            s.status = "ACTIVE";
        } else if (cardWorks) {
            o.status = "SUCCESS";
            s.status = "ACTIVE";
        } else {
            o.status = "FAILED";
            s.status = "UNPAID";
        }
        s.orders.add(o);
    }

    public synchronized void settle(String ref, boolean ok) {
        Subscription s = subs.get(ref);
        if (s == null || s.orders.isEmpty()) throw new IllegalArgumentException("abonelik yok: " + ref);
        Order o = s.orders.get(s.orders.size() - 1);
        if (ok) {
            o.status = "SUCCESS";
            s.status = "ACTIVE";
        } else {
            o.status = "FAILED";
            s.status = "UNPAID";
        }
    }

    private static String priceOf(String planCode) {
        return switch (planCode) {
            case "pro-aylik" -> "1499";
            case "pro-yillik" -> "14990";
            case "baslangic-aylik" -> "999";
            case "baslangic-yillik" -> "9990";
            default -> "0";
        };
    }

    private void handle(HttpExchange ex) throws IOException {
        try {
            synchronized (this) {
                if (down) {
                    respond(ex, 500, "{}");
                    return;
                }
                String method = ex.getRequestMethod();
                String path = ex.getRequestURI().getPath();
                String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                JsonNode req = body.isBlank() ? JSON.createObjectNode() : JSON.readTree(body);

                if ("POST".equals(method) && path.equals("/v2/subscription/checkoutform/initialize")) {
                    lastInitBody = req;
                    String token = "form-" + formSeq.incrementAndGet();
                    calls.add("init " + token);
                    Form f = new Form();
                    f.token = token;
                    f.planCode = req.path("pricingPlanReferenceCode").asText();
                    f.startActive = "ACTIVE".equals(req.path("subscriptionInitialStatus").asText());
                    forms.put(token, f);
                    ObjectNode out = JSON.createObjectNode();
                    out.put("status", "success");
                    out.put("token", token);
                    out.put("checkoutFormContent", "<script>form</script>");
                    out.put("tokenExpireTime", 1800);
                    respond(ex, 200, JSON.writeValueAsString(out));
                    return;
                }
                if ("POST".equals(method) && path.equals("/v2/subscription/card-update/checkoutform/initialize")) {
                    String token = "kart-" + cardSeq.incrementAndGet();
                    calls.add("init " + token);
                    Form f = new Form();
                    f.token = token;
                    f.planCode = "";
                    f.startActive = false;
                    forms.put(token, f);
                    ObjectNode out = JSON.createObjectNode();
                    out.put("status", "success");
                    out.put("token", token);
                    out.put("checkoutFormContent", "<script>form</script>");
                    out.put("tokenExpireTime", 1800);
                    respond(ex, 200, JSON.writeValueAsString(out));
                    return;
                }
                if ("GET".equals(method) && path.startsWith("/v2/subscription/checkoutform/")) {
                    String token = path.substring("/v2/subscription/checkoutform/".length());
                    Form f = forms.get(token);
                    if (f == null || !f.filled) {
                        ObjectNode out = JSON.createObjectNode();
                        out.put("status", "failure");
                        out.put("errorCode", "201600");
                        out.put("errorMessage", "Ödeme formu bulunamadı.");
                        respond(ex, 400, JSON.writeValueAsString(out));
                        return;
                    }
                    Subscription s = subs.get(f.subscriptionCode);
                    ObjectNode data = JSON.createObjectNode();
                    data.put("referenceCode", s.code);
                    data.put("customerReferenceCode", s.customerCode);
                    data.put("pricingPlanReferenceCode", s.planCode);
                    data.put("subscriptionStatus", s.status);
                    ObjectNode out = JSON.createObjectNode();
                    out.put("status", "success");
                    out.set("data", data);
                    respond(ex, 200, JSON.writeValueAsString(out));
                    return;
                }
                if ("GET".equals(method) && path.startsWith("/v2/subscription/pricing-plans/")) {
                    String code = path.substring("/v2/subscription/pricing-plans/".length());
                    calls.add("plan " + code);
                    ObjectNode data = JSON.createObjectNode();
                    data.put("referenceCode", code);
                    data.put("price", priceOf(code));
                    data.put("currencyCode", "TRY");
                    ObjectNode out = JSON.createObjectNode();
                    out.put("status", "success");
                    out.set("data", data);
                    respond(ex, 200, JSON.writeValueAsString(out));
                    return;
                }
                if ("GET".equals(method) && path.startsWith("/v2/subscription/subscriptions/")) {
                    String ref = path.substring("/v2/subscription/subscriptions/".length());
                    Subscription s = subs.get(ref);
                    if (s == null) {
                        respond(ex, 404, "{\"status\":\"failure\",\"errorCode\":\"201400\",\"errorMessage\":\"x\"}");
                        return;
                    }
                    ObjectNode item = JSON.createObjectNode();
                    item.put("referenceCode", s.code);
                    item.put("customerReferenceCode", s.customerCode);
                    item.put("pricingPlanReferenceCode", s.planCode);
                    item.put("subscriptionStatus", s.status);
                    ArrayNode orders = JSON.createArrayNode();
                    for (Order o : s.orders) {
                        ObjectNode on = JSON.createObjectNode();
                        on.put("referenceCode", o.code);
                        on.put("price", o.price);
                        on.put("currencyCode", "TRY");
                        on.put("startPeriod", o.startPeriod.toEpochMilli());
                        on.put("endPeriod", o.endPeriod.toEpochMilli());
                        boolean failedWaiting = "FAILED".equals(o.status) && failedStaysWaiting;
                        on.put("orderStatus", failedWaiting ? "WAITING" : o.status);
                        ArrayNode attempts = JSON.createArrayNode();
                        if (failedWaiting) {
                            ObjectNode attempt = JSON.createObjectNode();
                            attempt.put("createdDate", o.startPeriod.toEpochMilli());
                            attempt.put("paymentStatus", "FAILED");
                            attempts.add(attempt);
                        } else if ("SUCCESS".equals(o.status)) {
                            ObjectNode attempt = JSON.createObjectNode();
                            attempt.put("createdDate", o.startPeriod.toEpochMilli());
                            attempt.put("paymentStatus", "SUCCESS");
                            attempts.add(attempt);
                        }
                        on.set("paymentAttempts", attempts);
                        orders.add(on);
                    }
                    item.set("orders", orders);
                    ObjectNode out = JSON.createObjectNode();
                    out.put("status", "success");
                    out.set("data", item);
                    respond(ex, 200, JSON.writeValueAsString(out));
                    return;
                }
                if ("POST".equals(method) && path.startsWith("/v2/subscription/subscriptions/") && path.endsWith("/activate")) {
                    String ref = path.substring("/v2/subscription/subscriptions/".length(), path.length() - "/activate".length());
                    calls.add("activate " + ref);
                    Subscription s = subs.get(ref);
                    if (s == null || !"PENDING".equals(s.status)) {
                        respond(ex, 422, "{\"status\":\"failure\",\"errorCode\":\"201400\",\"errorMessage\":\"x\"}");
                        return;
                    }
                    addPeriod(s);
                    if (activateFailsAfterCharge) {
                        respond(ex, 500, "{}");
                        return;
                    }
                    respond(ex, 200, "{\"status\":\"success\"}");
                    return;
                }
                if ("POST".equals(method) && path.startsWith("/v2/subscription/subscriptions/") && path.endsWith("/cancel")) {
                    String ref = path.substring("/v2/subscription/subscriptions/".length(), path.length() - "/cancel".length());
                    calls.add("cancel " + ref);
                    if (cancelRejected) {
                        respond(ex, 422, "{\"status\":\"failure\",\"errorCode\":\"201403\",\"errorMessage\":\"x\"}");
                        return;
                    }
                    Subscription s = subs.get(ref);
                    if (s != null) s.status = "CANCELED";
                    respond(ex, 200, "{\"status\":\"success\"}");
                    return;
                }
                if ("POST".equals(method) && path.equals("/v2/subscription/operation/retry")) {
                    String ref = req.path("referenceCode").asText();
                    calls.add("retry " + ref);
                    for (Subscription s : subs.values()) {
                        for (Order o : s.orders) {
                            if (o.code.equals(ref)) {
                                if (cardWorks) {
                                    o.status = "SUCCESS";
                                    s.status = "ACTIVE";
                                } else {
                                    o.status = "FAILED";
                                }
                            }
                        }
                    }
                    respond(ex, 200, "{\"status\":\"success\"}");
                    return;
                }
                respond(ex, 404, "{\"status\":\"failure\",\"errorCode\":\"404\",\"errorMessage\":\"yok\"}");
            }
        } catch (Exception e) {
            respond(ex, 500, "{}");
        }
    }

    private static void respond(HttpExchange ex, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }
}
