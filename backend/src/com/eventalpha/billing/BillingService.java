package com.eventalpha.billing;

import com.eventalpha.api.ServiceUnavailableException;
import com.eventalpha.api.UnauthorizedException;
import com.eventalpha.config.AppConfig;
import com.eventalpha.data.Json;
import com.eventalpha.data.source.MiniJsonParser;
import com.eventalpha.data.store.JsonRecordStore;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * One-off Stripe payments for a month or a year of access. Only a webhook with a valid signature can mark
 * an order as paid. The plan is worked out from paid orders on every request, so it ends by itself when
 * the period runs out and as soon as an order is refunded.
 */
public final class BillingService {
    private static final Duration SIGNATURE_TOLERANCE = Duration.ofMinutes(5);
    /** Stripe accepts 30 minutes to 24 hours. */
    private static final Duration CHECKOUT_TTL = Duration.ofMinutes(35);
    private static final Duration PENDING_REUSE = Duration.ofMinutes(20);

    private final JsonRecordStore orders;
    private final Clock clock;
    private final String secretKey;
    private final String webhookSecret;
    private final String apiBase;
    private final String publicUrl;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public BillingService(AppConfig config, Clock clock) {
        this.orders = new JsonRecordStore(config.storageDir().resolve("orders.db.json"), "orderId");
        this.clock = clock;
        this.secretKey = config.get("STRIPE_SECRET_KEY");
        this.webhookSecret = config.get("STRIPE_WEBHOOK_SECRET");
        this.apiBase = config.get("STRIPE_API_BASE", "https://api.stripe.com");
        this.publicUrl = config.get("EVENT_ALPHA_PUBLIC_URL", "http://localhost:5173").replaceAll("/+$", "");
    }

    /** Both keys are needed: without the webhook secret a customer could pay and never be activated. */
    public boolean enabled() {
        return secretKey != null && webhookSecret != null;
    }

    public synchronized Map<String, Object> startCheckout(String userId, String planCode, String cycleCode) {
        PlanTier plan = PlanTier.fromCode(planCode);
        if (!plan.paid()) {
            throw new IllegalArgumentException("免费版不需要付款");
        }
        if (!"monthly".equals(cycleCode) && !"yearly".equals(cycleCode)) {
            throw new IllegalArgumentException("付款周期仅支持 monthly/yearly");
        }
        if (!enabled()) {
            throw new ServiceUnavailableException("支付尚未开通");
        }
        Instant now = clock.instant();
        // A second click returns the page that is already open instead of creating another charge.
        Map<String, Object> open = orders.find(order -> userId.equals(order.get("userId"))
                && "pending".equals(order.get("status"))
                && plan.code().equals(order.get("plan"))
                && cycleCode.equals(order.get("cycle"))
                && Json.text(order.get("checkoutUrl")) != null
                && createdAt(order).plus(PENDING_REUSE).isAfter(now)).orElse(null);
        if (open != null) {
            return toClient(open);
        }

        Instant expiresAt = now.plus(CHECKOUT_TTL);
        Map<String, Object> order = new LinkedHashMap<>();
        order.put("orderId", "ord_" + UUID.randomUUID().toString().replace("-", ""));
        order.put("userId", userId);
        order.put("plan", plan.code());
        order.put("cycle", cycleCode);
        order.put("amountMinor", plan.priceCny("yearly".equals(cycleCode)) * 100L);
        order.put("currency", "cny");
        order.put("status", "pending");
        order.put("refundedMinor", 0L);
        order.put("createdAt", now.toString());
        order.put("expiresAt", expiresAt.toString());
        // Saved before calling Stripe so that a webhook can never refer to an order we do not know.
        orders.put(order);
        try {
            Map<String, Object> session = createSession(order, plan, expiresAt);
            String url = Json.text(session.get("url"));
            String sessionId = Json.text(session.get("id"));
            if (url == null || sessionId == null) {
                throw new IOException("Stripe response has no checkout link");
            }
            order.put("checkoutUrl", url);
            order.put("stripeSessionId", sessionId);
            orders.put(order);
            return toClient(order);
        } catch (IOException exception) {
            order.put("status", "failed");
            orders.put(order);
            System.err.println("[Billing] checkout failed: " + exception.getMessage());
            throw new ServiceUnavailableException("支付平台暂时无法创建付款页面，请稍后再试", exception);
        }
    }

    private Map<String, Object> createSession(Map<String, Object> order, PlanTier plan, Instant expiresAt) throws IOException {
        String orderId = String.valueOf(order.get("orderId"));
        String period = "yearly".equals(order.get("cycle")) ? "年付（12 个月）" : "月付（1 个月）";
        Map<String, String> form = new LinkedHashMap<>();
        form.put("mode", "payment");
        form.put("success_url", publicUrl + "/?checkout=success&order=" + orderId);
        form.put("cancel_url", publicUrl + "/?checkout=cancelled&order=" + orderId);
        form.put("client_reference_id", orderId);
        form.put("metadata[order_id]", orderId);
        form.put("payment_intent_data[metadata][order_id]", orderId);
        form.put("expires_at", String.valueOf(expiresAt.getEpochSecond()));
        // Keeps the charge in CNY so the webhook amount can be compared with the order.
        form.put("adaptive_pricing[enabled]", "false");
        form.put("line_items[0][quantity]", "1");
        form.put("line_items[0][price_data][currency]", "cny");
        form.put("line_items[0][price_data][unit_amount]", String.valueOf(order.get("amountMinor")));
        form.put("line_items[0][price_data][product_data][name]", "Event Alpha " + plan.title() + " " + period);
        String body = form.entrySet().stream()
                .map(entry -> URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8) + "="
                        + URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
        HttpRequest request = HttpRequest.newBuilder(URI.create(apiBase + "/v1/checkout/sessions"))
                .timeout(Duration.ofSeconds(20))
                .header("Authorization", "Bearer " + secretKey)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header("Idempotency-Key", orderId)
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200) {
                throw new IOException("Stripe returned HTTP " + response.statusCode());
            }
            return Json.map(MiniJsonParser.parse(response.body()));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted", exception);
        }
    }

    /** Applies one Stripe event. Repeated and out-of-order deliveries lead to the same final state. */
    public synchronized String handleWebhook(byte[] rawBody, String signatureHeader) {
        if (webhookSecret == null) {
            throw new ServiceUnavailableException("STRIPE_WEBHOOK_SECRET is not configured");
        }
        if (!validSignature(rawBody, signatureHeader)) {
            throw new UnauthorizedException("Invalid Stripe signature");
        }
        Map<String, Object> event = Json.map(MiniJsonParser.parse(new String(rawBody, StandardCharsets.UTF_8)));
        String type = Json.text(event.get("type"), "");
        Map<String, Object> object = Json.map(Json.map(event.get("data")).get("object"));
        if (object.isEmpty()) {
            System.err.println("[Billing] event " + type + " has no object; use a snapshot webhook, not a thin one");
            return "ignored";
        }
        return switch (type) {
            case "checkout.session.completed", "checkout.session.async_payment_succeeded" -> applyPayment(object);
            case "checkout.session.async_payment_failed" -> closeUnpaid(object, "failed");
            case "checkout.session.expired" -> closeUnpaid(object, "expired");
            case "charge.refunded" -> applyRefund(object);
            default -> "ignored";
        };
    }

    private String applyPayment(Map<String, Object> session) {
        Map<String, Object> order = orderOf(session);
        if (order == null) {
            return "ignored";
        }
        String paymentIntent = Json.text(session.get("payment_intent"));
        if (paymentIntent != null) {
            order.put("paymentIntentId", paymentIntent);
        }
        if (!"paid".equals(session.get("payment_status"))) {
            orders.put(order);
            return "awaiting_payment";
        }
        if (order.get("paidAt") != null) {
            return "already_applied";
        }
        long amount = Json.longValue(session.get("amount_total"), -1);
        if (amount != amountMinor(order) || !"cny".equalsIgnoreCase(Json.text(session.get("currency"), ""))) {
            order.put("status", "review");
            orders.put(order);
            System.err.println("[Billing] amount does not match order " + order.get("orderId"));
            return "amount_mismatch";
        }
        order.put("paidAt", clock.instant().toString());
        order.put("status", fullyRefunded(order) ? "refunded" : "paid");
        orders.put(order);
        return String.valueOf(order.get("status"));
    }

    private String closeUnpaid(Map<String, Object> session, String status) {
        Map<String, Object> order = orderOf(session);
        if (order == null || order.get("paidAt") != null) {
            return "ignored";
        }
        order.put("status", status);
        orders.put(order);
        return status;
    }

    /** A full refund ends access at once; a partial refund is recorded and leaves the plan in place. */
    private String applyRefund(Map<String, Object> charge) {
        String paymentIntent = Json.text(charge.get("payment_intent"));
        String orderId = Json.text(Json.map(charge.get("metadata")).get("order_id"));
        Map<String, Object> order = orders.find(item -> paymentIntent != null && paymentIntent.equals(item.get("paymentIntentId"))
                || orderId != null && orderId.equals(item.get("orderId"))).orElse(null);
        if (order == null) {
            return "ignored";
        }
        long refunded = Math.max(Json.longValue(charge.get("amount_refunded"), 0), refundedMinor(order));
        order.put("refundedMinor", refunded);
        order.put("refundedAt", clock.instant().toString());
        if (fullyRefunded(order)) {
            order.put("status", "refunded");
            // Kept from the first notice: a repeated one must not extend the time that was used.
            order.putIfAbsent("closedAt", clock.instant().toString());
        }
        orders.put(order);
        return fullyRefunded(order) ? "refunded" : "partially_refunded";
    }

    private Map<String, Object> orderOf(Map<String, Object> session) {
        String orderId = Json.text(Json.map(session.get("metadata")).get("order_id"));
        Map<String, Object> order = orderId == null ? null
                : orders.find(item -> orderId.equals(item.get("orderId"))).orElse(null);
        if (order == null) {
            System.err.println("[Billing] webhook refers to an unknown order: " + orderId);
        }
        return order;
    }

    private boolean validSignature(byte[] rawBody, String header) {
        if (header == null) {
            return false;
        }
        String timestamp = null;
        List<String> signatures = new ArrayList<>();
        for (String part : header.split(",")) {
            String[] pair = part.trim().split("=", 2);
            if (pair.length == 2 && "t".equals(pair[0])) {
                timestamp = pair[1];
            } else if (pair.length == 2 && "v1".equals(pair[0])) {
                signatures.add(pair[1]);
            }
        }
        long signedAt = Json.longValue(timestamp, -1);
        if (signedAt < 0) {
            return false;
        }
        byte[] expected;
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(webhookSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            mac.update((timestamp + ".").getBytes(StandardCharsets.UTF_8));
            expected = HexFormat.of().formatHex(mac.doFinal(rawBody)).getBytes(StandardCharsets.US_ASCII);
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException(exception);
        }
        boolean matches = false;
        for (String signature : signatures) {
            matches |= MessageDigest.isEqual(expected, signature.getBytes(StandardCharsets.US_ASCII));
        }
        return matches && Math.abs(clock.instant().getEpochSecond() - signedAt) <= SIGNATURE_TOLERANCE.toSeconds();
    }

    private List<PaidTime.Segment> paidTime(String userId) {
        List<PaidTime.Purchase> purchases = orders.listByUser(userId).stream()
                .filter(order -> order.get("paidAt") != null && List.of("paid", "refunded").contains(order.get("status")))
                .map(order -> new PaidTime.Purchase(String.valueOf(order.get("orderId")),
                        PlanTier.fromCode(Json.text(order.get("plan"))), "yearly".equals(order.get("cycle")) ? 12 : 1,
                        Json.instant(order.get("paidAt")), closedAt(order)))
                .toList();
        return PaidTime.schedule(purchases);
    }

    private static Instant closedAt(Map<String, Object> order) {
        if (!"refunded".equals(order.get("status"))) {
            return null;
        }
        return Json.instant(order.getOrDefault("closedAt", order.get("refundedAt")));
    }

    /** The plan that is running now, how long it lasts, and the paid time waiting behind it. */
    public Entitlement entitlement(String userId) {
        Instant now = clock.instant();
        PlanTier tier = PlanTier.FREE;
        PlanTier nextTier = PlanTier.FREE;
        Instant expiresAt = null;
        Instant nextExpiresAt = null;
        for (PaidTime.Segment segment : paidTime(userId)) {
            if (!segment.end().isAfter(now)) {
                continue;
            }
            if (tier == PlanTier.FREE && !segment.start().isAfter(now) || nextTier == PlanTier.FREE && segment.tier() == tier) {
                tier = segment.tier();
                expiresAt = segment.end();
            } else if (nextTier == PlanTier.FREE || segment.tier() == nextTier) {
                nextTier = segment.tier();
                nextExpiresAt = segment.end();
            } else {
                break;
            }
        }
        return new Entitlement(tier, expiresAt, nextTier, nextExpiresAt);
    }

    public List<Map<String, Object>> ordersFor(String userId) {
        List<PaidTime.Segment> segments = paidTime(userId);
        return orders.listByUser(userId).stream()
                .sorted(Comparator.comparing(BillingService::createdAt).reversed())
                .map(order -> {
                    Map<String, Object> view = toClient(order);
                    List<PaidTime.Segment> own = segments.stream()
                            .filter(segment -> segment.orderId().equals(order.get("orderId"))).toList();
                    view.put("periodStart", own.isEmpty() ? null : own.get(0).start().toString());
                    view.put("periodEnd", own.isEmpty() ? null : own.get(own.size() - 1).end().toString());
                    return view;
                })
                .toList();
    }

    private Map<String, Object> toClient(Map<String, Object> order) {
        String status = String.valueOf(order.get("status"));
        Instant expiresAt = Json.instant(order.get("expiresAt"));
        if ("pending".equals(status) && expiresAt != null && expiresAt.isBefore(clock.instant())) {
            status = "expired";
        }
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("orderId", order.get("orderId"));
        view.put("plan", order.get("plan"));
        view.put("cycle", order.get("cycle"));
        view.put("amountCny", amountMinor(order) / 100);
        view.put("refundedCny", refundedMinor(order) / 100.0);
        view.put("status", status);
        view.put("createdAt", order.get("createdAt"));
        view.put("expiresAt", order.get("expiresAt"));
        view.put("paidAt", order.get("paidAt"));
        view.put("checkoutUrl", "pending".equals(status) ? order.get("checkoutUrl") : null);
        return view;
    }

    private static Instant createdAt(Map<String, Object> order) {
        return Json.instant(order.get("createdAt"));
    }

    private static long amountMinor(Map<String, Object> order) {
        return Json.longValue(order.get("amountMinor"), 0);
    }

    private static long refundedMinor(Map<String, Object> order) {
        return Json.longValue(order.get("refundedMinor"), 0);
    }

    private static boolean fullyRefunded(Map<String, Object> order) {
        return refundedMinor(order) >= amountMinor(order);
    }
}
