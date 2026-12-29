package com.eventalpha.api;

import com.eventalpha.alerts.EmailAlertService;
import com.eventalpha.auth.AuthService;
import com.eventalpha.auth.SmtpMailSender;
import com.eventalpha.billing.BillingService;
import com.eventalpha.billing.FunnelLog;
import com.eventalpha.billing.PlanTier;
import com.eventalpha.billing.SourceLicences;
import com.eventalpha.config.AppConfig;
import com.eventalpha.data.Json;
import com.eventalpha.data.PlatformService;
import com.eventalpha.data.source.MiniJsonParser;
import com.eventalpha.data.source.SecEdgarAtomCollector;
import com.eventalpha.model.EventSignal;
import com.eventalpha.ops.ClassificationAudit;
import com.eventalpha.ops.UptimeReport;
import com.eventalpha.prices.PriceStore;
import com.eventalpha.research.DealService;
import com.eventalpha.research.PerformanceService;
import com.eventalpha.rules.RuleService;
import com.eventalpha.terms.DealEndReason;
import com.eventalpha.terms.DealStatus;
import com.eventalpha.terms.TermField;
import com.eventalpha.terms.TermKind;
import com.eventalpha.terms.TermService;
import com.eventalpha.web.PublicSite;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * HTTP API. The plan is worked out here for every request, from the login token or the API key, and handed
 * to the services, so the browser never decides what a caller may see.
 */
public class EventAlphaServer {
    private static final int MAX_BODY_BYTES = 1024 * 1024;
    private static final int EXPORT_PAGE = 100;
    private static final int EXPORT_MAX_ROWS = 5000;

    private final AppConfig config;
    private final Clock clock;
    private final PlatformService platform;
    private final BillingService billing;
    private final AuthService auth;
    private final RuleService rules;
    private final FunnelLog funnel;
    private final TermService terms;
    private final DealService deals;
    private final PerformanceService performance;
    private final EmailAlertService emailAlerts;
    private final ClassificationAudit audit;
    private final List<String> reviewerEmails;
    private final PublicSite site;
    private final ScheduledExecutorService background = Executors.newScheduledThreadPool(2);
    private final ApiKeyRegistry apiKeys;
    private final boolean registrationOpen;
    private final Map<String, Handler> routes = new LinkedHashMap<>();
    private final ExecutorService executor = Executors.newFixedThreadPool(16);
    private final HttpServer http;

    @FunctionalInterface
    private interface Handler {
        /** The returned value is sent as JSON; null means the handler already answered. */
        Object handle(Request request) throws IOException;
    }

    public EventAlphaServer(int port, AppConfig config, Clock clock) throws IOException {
        this.config = config;
        this.clock = clock;
        SourceLicences.requireForPayments(config);
        // Bind first: if another copy is running, stop before touching its storage.
        this.http = HttpServer.create(new InetSocketAddress(port), 0);
        this.platform = new PlatformService(config, clock);
        this.billing = new BillingService(config, clock);
        SmtpMailSender mail = SmtpMailSender.fromConfig(config);
        boolean showCode = config.flag("EVENT_ALPHA_DEBUG_CODE");
        this.registrationOpen = mail != null || showCode;
        this.auth = new AuthService(config.storageDir(), mail, showCode, clock, billing::entitlement);
        this.funnel = new FunnelLog(config.storageDir());
        this.apiKeys = new ApiKeyRegistry(config);
        PriceStore prices = new PriceStore(config);
        this.terms = new TermService(config, platform::allEvents, clock);
        this.deals = new DealService(terms, prices, clock);
        this.rules = new RuleService(config.storageDir(), platform, deals::changes, clock);
        this.performance = new PerformanceService(config, terms, prices, platform::history);
        this.emailAlerts = new EmailAlertService(config, mail, rules, platform, userId -> billing.entitlement(userId).tier(),
                userId -> String.valueOf(auth.user(userId).get("email")), clock);
        this.audit = new ClassificationAudit(config.storageDir(), clock);
        this.reviewerEmails = config.list("EVENT_ALPHA_REVIEWERS", "");
        this.site = new PublicSite(config, clock, () -> platform.visibleEvents(PlanTier.FREE), platform::allEvents,
                event -> deals.describe(event, PlanTier.FREE));
        registerRoutes();
        registerReviewRoutes();
        http.createContext("/", this::dispatch);
        http.setExecutor(executor);
    }

    public void start() {
        platform.start();
        repeat("Terms", 60, () -> terms.extractPending(20));
        repeat("Mail", 15, emailAlerts::deliverDue);
        http.start();
    }

    @FunctionalInterface
    private interface Job {
        void run() throws Exception;
    }

    private void repeat(String name, int seconds, Job job) {
        background.scheduleWithFixedDelay(() -> {
            try {
                job.run();
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            } catch (Exception exception) {
                // An exception that escapes would silently cancel the schedule.
                System.err.println("[" + name + "] " + exception);
            }
        }, 1, seconds, TimeUnit.SECONDS);
    }

    public void stop() {
        background.shutdownNow();
        http.stop(0);
        executor.shutdown();
        platform.close();
    }

    public int port() {
        return http.getAddress().getPort();
    }

    private void registerRoutes() {
        routes.put("GET /", request -> Map.of("name", "Event Alpha API", "health", "/api/health"));
        routes.put("GET /api/health", request -> Map.of("status", "ok", "time", clock.instant().toString()));

        routes.put("GET /api/dashboard", request -> platform.dashboard(request.tier()));
        routes.put("GET /api/events", request -> platform.events(request.query, request.tier()));
        routes.put("GET /api/events/export", this::exportCsv);
        routes.put("GET /api/calendar", request -> {
            Map<String, Object> output = new LinkedHashMap<>(platform.calendar(request.query.get("month"), request.tier()));
            String userId = request.userId();
            output.put("deadlines", deals.deadlines(platform.visibleEvents(request.tier()), request.tier(),
                    userId == null ? event -> false : rules.watched(userId, request.tier())));
            return output;
        });
        routes.put("GET /api/brief", request -> platform.brief(request.tier()));
        routes.put("GET /api/templates", request -> platform.templates());
        routes.put("GET /api/v1/ingestion/status", request -> platform.ingestionStatus());
        routes.put("POST /api/v1/ingestion/refresh", request -> {
            request.requireUser();
            return platform.refreshIngestion();
        });
        routes.put("GET /api/v1/sources/catalog", request -> Map.of("items", platform.sourceCatalog()));

        // Data API: always the delayed free feed, or the plan that belongs to the key.
        routes.put("GET /api/v1/public/events", request -> platform.events(request.query, PlanTier.FREE));
        routes.put("GET /api/v1/pro/events", request -> platform.events(request.query, request.apiTier()));

        routes.put("GET /api/v1/alerts/rules", request -> rules.list(request.requireUser(), request.tier(), "alert"));
        routes.put("POST /api/v1/alerts/rules", request -> {
            rules.saveAlert(request.requireUser(), request.tier(), request.json());
            return rules.list(request.requireUser(), request.tier(), "alert");
        });
        routes.put("POST /api/v1/alerts/rules/delete", request -> {
            rules.delete(request.requireUser(), Json.text(request.json().get("id"), ""));
            return rules.list(request.requireUser(), request.tier(), "alert");
        });
        routes.put("GET /api/v1/watchlist/rules", request -> rules.watchlist(request.requireUser(), request.tier()));
        routes.put("POST /api/v1/watchlist/rules", request -> {
            rules.saveWatch(request.requireUser(), request.tier(), request.json());
            return rules.watchlist(request.requireUser(), request.tier());
        });
        routes.put("POST /api/v1/watchlist/rules/delete", request -> {
            rules.delete(request.requireUser(), Json.text(request.json().get("id"), ""));
            return rules.watchlist(request.requireUser(), request.tier());
        });
        routes.put("GET /api/v1/notifications", request ->
                rules.triggers(request.requireUser(), request.tier(), request.query));
        routes.put("POST /api/v1/notifications/read", request -> {
            String id = Json.text(request.json().get("id"));
            if (id == null) {
                throw new IllegalArgumentException("缺少通知编号");
            }
            rules.markRead(request.requireUser(), id);
            return Map.of("ok", true);
        });
        routes.put("POST /api/v1/notifications/read-all", request -> {
            rules.markRead(request.requireUser(), null);
            return Map.of("ok", true);
        });

        routes.put("GET /api/v1/email/settings", request -> emailAlerts.view(request.requireUser()));
        routes.put("POST /api/v1/email/settings", request -> {
            Map<String, Object> body = request.json();
            return emailAlerts.save(request.requireUser(), Json.bool(body.get("instant"), false), Json.bool(body.get("digest"), false));
        });
        routes.put("POST /api/v1/email/unsubscribe", request -> {
            emailAlerts.unsubscribe(Json.text(request.json().get("token")));
            return Map.of("ok", true);
        });

        routes.put("GET /api/v1/deals", request -> deals.list(platform.visibleEvents(request.tier()), request.tier()));
        routes.put("GET /api/v1/performance", request ->
                performance.report(platform.visibleEvents(request.tier()), request.tier()));

        routes.put("GET /api/v1/billing/plans", request -> {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("items", Arrays.stream(PlanTier.values()).map(PlanTier::toMap).toList());
            payload.put("billingEnabled", billing.enabled());
            payload.put("registrationOpen", registrationOpen);
            payload.put("historyStart", platform.historyStart());
            return payload;
        });
        routes.put("GET /api/v1/billing/orders", request -> Map.of("items", billing.ordersFor(request.requireUser())));
        routes.put("POST /api/v1/billing/checkout/start", request -> {
            Map<String, Object> body = request.json();
            return billing.startCheckout(request.requireUser(), Json.text(body.get("plan")), Json.text(body.get("cycle")));
        });
        // The signature covers the exact bytes, so the body is passed on unparsed.
        routes.put("POST /api/v1/billing/webhook/stripe", request ->
                Map.of("result", billing.handleWebhook(request.body(), request.header("Stripe-Signature"))));
        routes.put("POST /api/v1/metrics/funnel/track", request -> {
            Map<String, Object> body = request.json();
            funnel.track(request.userId(), Json.text(body.get("step"), ""), Json.text(body.get("sessionId")),
                    Json.text(body.get("source")));
            return Map.of("ok", true);
        });
        routes.put("GET /api/v1/metrics/funnel", request -> {
            request.requireAdmin();
            return funnel.report(clock.instant().minus(Duration.ofDays(30)));
        });

        routes.put("POST /api/auth/send-code", request ->
                auth.sendCode(Json.text(request.json().get("email")), request.client()));
        routes.put("POST /api/auth/register", request -> {
            Map<String, Object> body = request.json();
            return auth.register(Json.text(body.get("email")), Json.text(body.get("code")), password(body));
        });
        routes.put("POST /api/auth/login", request -> {
            Map<String, Object> body = request.json();
            return auth.login(Json.text(body.get("email")), password(body));
        });
        routes.put("GET /api/auth/me", request -> Map.of("user", auth.user(request.requireUser()),
                "reviewer", request.isReviewer()));
        routes.put("POST /api/auth/me", request -> Map.of("user",
                auth.updateNickname(request.requireUser(), Json.text(request.json().get("nickname")))));
        routes.put("POST /api/auth/logout", request -> {
            auth.logout(request.token());
            return Map.of("ok", true);
        });
    }

    /** Only accounts listed in EVENT_ALPHA_REVIEWERS. */
    private void registerReviewRoutes() {
        routes.put("GET /api/v1/review/terms", request -> {
            request.requireReviewer();
            Map<String, Object> output = new LinkedHashMap<>(reviewQueue());
            String eventId = request.query.get("eventId");
            output.put("opened", eventId == null ? null : terms.reviewItem(anyEvent(eventId)));
            return output;
        });
        routes.put("POST /api/v1/review/terms", request -> {
            String reviewer = request.requireReviewer();
            Map<String, Object> body = request.json();
            EventSignal event = anyEvent(Json.text(body.get("eventId"), ""));
            if ("approve".equals(body.get("decision"))) {
                terms.approve(reviewer, event, body);
            } else if ("reject".equals(body.get("decision"))) {
                terms.reject(reviewer, event, body);
            } else if ("confirm".equals(body.get("decision"))) {
                terms.confirm(reviewer, event, body);
            } else {
                throw new IllegalArgumentException("请选择发布或没有可发布的条款");
            }
            return reviewQueue();
        });
        routes.put("GET /api/v1/review/audit", request -> {
            request.requireReviewer();
            return audit.report();
        });
        routes.put("POST /api/v1/review/audit/start", request -> {
            request.requireReviewer();
            audit.start(platform.allEvents());
            return audit.report();
        });
        routes.put("POST /api/v1/review/audit", request -> {
            String reviewer = request.requireReviewer();
            Map<String, Object> body = request.json();
            audit.judge(reviewer, Json.text(body.get("eventId"), ""), Json.text(body.get("verdict")));
            return audit.report();
        });
        routes.put("GET /api/v1/review/operations", request -> {
            request.requireReviewer();
            return Map.of("sources", UptimeReport.read(config.storageDir(), platform.activeCollectors(), clock),
                    "comparedDays", SecEdgarAtomCollector.comparedDays(config.storageDir(), 14),
                    "mail", emailAlerts.latencyReport());
        });
    }

    private EventSignal anyEvent(String id) {
        return platform.allEvents().stream().filter(item -> item.id().equals(id)).findFirst()
                .orElseThrow(() -> new NoSuchElementException("事件不存在"));
    }

    private Map<String, Object> reviewQueue() {
        return Map.of(
                "items", terms.queue(),
                "statuses", Arrays.stream(DealStatus.values()).map(status -> Map.of("code", status.name(),
                        "label", status.label(), "ended", status.ended())).toList(),
                "endReasons", Arrays.stream(DealEndReason.values())
                        .map(reason -> Map.of("code", reason.name(), "label", reason.label())).toList(),
                "kinds", Arrays.stream(TermKind.values())
                        .map(kind -> Map.of("code", kind.name(), "label", kind.label())).toList(),
                "fields", Arrays.stream(TermField.values()).map(field -> Map.of("code", field.name(),
                        "label", field.label(), "kind", field.kind().name(), "type", field.type())).toList());
    }

    private static String password(Map<String, Object> body) {
        Object password = body.get("password");
        return password == null ? null : String.valueOf(password);
    }

    /** /api/events/{id} and /api/events/{id}/versions */
    private Object event(Request request, String path) throws IOException {
        String[] parts = path.substring("/api/events/".length()).split("/");
        PlanTier tier = request.tier();
        EventSignal event = platform.visibleEvent(parts[0], tier)
                .orElseThrow(() -> new NoSuchElementException("事件不存在，或仍在当前套餐的延迟时间内"));
        if (parts.length == 1) {
            Map<String, Object> card = PlatformService.toCard(event, tier);
            card.put("terms", deals.describe(event, tier));
            card.put("dealProgress", deals.progress(event, platform.visibleEvents(tier), tier));
            card.put("publicPath", site.pathOf(event));
            return card;
        }
        if (parts.length == 2 && "versions".equals(parts[1])) {
            if (!tier.paid()) {
                throw new ForbiddenException("公告修订历史需要 Pro 或 Desk 套餐");
            }
            return Map.of("items", platform.versions(event.id()));
        }
        throw new NoSuchElementException("Not found");
    }

    private Object exportCsv(Request request) throws IOException {
        PlanTier tier = request.tier();
        if (!tier.paid()) {
            throw new ForbiddenException("导出 CSV 需要 Pro 或 Desk 套餐");
        }
        StringBuilder csv = new StringBuilder("\uFEFF");
        csv.append("发布时间(UTC),首次采集(UTC),市场,代码,公司,类型,标题,方向,优先级分,评级,版本,需人工复核,原文链接\r\n");
        Map<String, String> query = new LinkedHashMap<>(request.query);
        query.put("limit", String.valueOf(EXPORT_PAGE));
        for (int offset = 0; offset < EXPORT_MAX_ROWS; offset += EXPORT_PAGE) {
            query.put("offset", String.valueOf(offset));
            Map<String, Object> page = platform.events(query, tier);
            for (Map<String, Object> item : Json.maps(page.get("items"))) {
                Map<String, Object> score = Json.map(item.get("score"));
                List<Object> row = Arrays.asList(item.get("publishedAt"), item.get("firstSeenAt"),
                        Json.map(item.get("market")).get("label"), item.get("ticker"), item.get("companyName"),
                        item.get("eventLabel"), item.get("eventType"), label(item.get("direction")), score.get("total"),
                        score.get("rating"), item.get("version"), Json.bool(item.get("manualReview"), false) ? "是" : "否",
                        item.get("sourceUrl"));
                csv.append(row.stream().map(EventAlphaServer::csvCell).collect(Collectors.joining(","))).append("\r\n");
            }
            if (!Json.bool(Json.map(page.get("paging")).get("hasNext"), false)) {
                break;
            }
        }
        request.exchange.getResponseHeaders().set("Content-Disposition", "attachment; filename=\"event-alpha.csv\"");
        send(request.exchange, 200, "text/csv; charset=utf-8", csv.toString().getBytes(StandardCharsets.UTF_8));
        return null;
    }

    private static Object label(Object value) {
        return value instanceof Map<?, ?> map ? map.get("label") : value;
    }

    /** Issuer-written text can start with a formula character, which spreadsheets would execute. */
    private static String csvCell(Object value) {
        String text = value == null ? "" : String.valueOf(value);
        if (!text.isEmpty() && "=+-@\t\r".indexOf(text.charAt(0)) >= 0) {
            text = "'" + text;
        }
        return "\"" + text.replace("\"", "\"\"") + "\"";
    }

    private void dispatch(HttpExchange exchange) {
        try (exchange) {
            try {
                String path = exchange.getRequestURI().getPath();
                String method = exchange.getRequestMethod();
                if (PublicSite.handles(path) && ("GET".equals(method) || "HEAD".equals(method))) {
                    sendPage(exchange, site.page(path, parseQuery(exchange.getRequestURI().getRawQuery())), "HEAD".equals(method));
                    return;
                }
                Request request = new Request(exchange);
                Handler handler = routes.get(method + " " + path);
                Object payload;
                if (handler != null) {
                    payload = handler.handle(request);
                } else if (path.startsWith("/api/events/") && "GET".equals(method)) {
                    payload = event(request, path);
                } else if (routes.keySet().stream().anyMatch(route -> route.endsWith(" " + path))) {
                    sendError(exchange, 405, "Method not allowed");
                    return;
                } else {
                    throw new NoSuchElementException("Not found");
                }
                if (payload != null) {
                    sendJson(exchange, 200, payload);
                }
            } catch (UnauthorizedException exception) {
                sendError(exchange, 401, exception.getMessage());
            } catch (ForbiddenException exception) {
                sendError(exchange, 403, exception.getMessage());
            } catch (NoSuchElementException exception) {
                sendError(exchange, 404, exception.getMessage());
            } catch (ConflictException exception) {
                sendError(exchange, 409, exception.getMessage());
            } catch (TooManyRequestsException exception) {
                sendError(exchange, 429, exception.getMessage());
            } catch (ServiceUnavailableException exception) {
                sendError(exchange, 503, exception.getMessage());
            } catch (IllegalArgumentException exception) {
                sendError(exchange, 400, exception.getMessage());
            } catch (RuntimeException exception) {
                exception.printStackTrace();
                sendError(exchange, 500, "服务器内部错误，请稍后再试");
            }
        } catch (IOException exception) {
            // The client went away; nobody is left to answer.
            System.err.println("[Http] " + exception.getMessage());
        }
    }

    private static void sendError(HttpExchange exchange, int status, String message) throws IOException {
        sendJson(exchange, status, Map.of("error", message == null ? "error" : message));
    }

    private static void sendPage(HttpExchange exchange, PublicSite.Page page, boolean headOnly) throws IOException {
        byte[] body = page.body().getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", page.contentType());
        exchange.getResponseHeaders().set("Cache-Control", page.status() == 200 ? "public, max-age=300" : "no-store");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.getResponseHeaders().set("Content-Security-Policy",
                "default-src 'none'; style-src 'unsafe-inline'; base-uri 'none'; frame-ancestors 'none'");
        if (!page.indexable()) {
            exchange.getResponseHeaders().set("X-Robots-Tag", "noindex");
        }
        if (page.location() != null) {
            exchange.getResponseHeaders().set("Location", page.location());
        }
        if (headOnly || body.length == 0) {
            exchange.sendResponseHeaders(page.status(), -1);
            return;
        }
        exchange.sendResponseHeaders(page.status(), body.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(body);
        }
    }

    private static void sendJson(HttpExchange exchange, int status, Object payload) throws IOException {
        exchange.getResponseHeaders().set("X-Robots-Tag", "noindex");
        send(exchange, status, "application/json; charset=utf-8", JsonUtil.toJson(payload).getBytes(StandardCharsets.UTF_8));
    }

    private static void send(HttpExchange exchange, int status, String contentType, byte[] body) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(body);
        }
    }

    private final class Request {
        private final HttpExchange exchange;
        private final Map<String, String> query;
        private PlanTier tier;

        private Request(HttpExchange exchange) {
            this.exchange = exchange;
            this.query = parseQuery(exchange.getRequestURI().getRawQuery());
        }

        private String header(String name) {
            return exchange.getRequestHeaders().getFirst(name);
        }

        private String token() {
            String authorization = header("Authorization");
            return authorization != null && authorization.regionMatches(true, 0, "Bearer ", 0, 7)
                    ? authorization.substring(7).trim() : null;
        }

        private String userId() {
            return auth.userIdForToken(token());
        }

        private String requireUser() {
            String userId = userId();
            if (userId == null) {
                throw new UnauthorizedException("请先登录");
            }
            return userId;
        }

        /** Guests get the free plan. */
        private PlanTier tier() {
            if (tier == null) {
                String userId = userId();
                tier = userId == null ? PlanTier.FREE : billing.entitlement(userId).tier();
            }
            return tier;
        }

        private PlanTier apiTier() {
            PlanTier keyTier = apiKeys.resolveTier(header("X-API-Key"));
            if (keyTier != null) {
                return keyTier;
            }
            if (header("X-API-Key") != null) {
                throw new UnauthorizedException("Invalid API key");
            }
            requireUser();
            if (tier() != PlanTier.DESK) {
                throw new ForbiddenException("数据 API 需要 Desk 套餐");
            }
            return tier();
        }

        private boolean isReviewer() {
            String userId = userId();
            return userId != null && reviewerEmails.contains(String.valueOf(auth.user(userId).get("email")));
        }

        private String requireReviewer() {
            String userId = requireUser();
            if (!isReviewer()) {
                throw new ForbiddenException("只有复核人员可以使用");
            }
            return userId;
        }

        private void requireAdmin() {
            String expected = config.get("EVENT_ALPHA_ADMIN_KEY");
            String actual = header("X-Admin-Key");
            if (expected == null || actual == null || !MessageDigest.isEqual(
                    expected.getBytes(StandardCharsets.UTF_8), actual.getBytes(StandardCharsets.UTF_8))) {
                throw new UnauthorizedException("Admin key required");
            }
        }

        /** X-Forwarded-For can be forged, so it only counts behind a proxy the operator has declared. */
        private String client() {
            String forwarded = config.flag("EVENT_ALPHA_TRUST_PROXY") ? header("X-Forwarded-For") : null;
            if (forwarded != null) {
                return forwarded.substring(forwarded.lastIndexOf(',') + 1).trim();
            }
            return exchange.getRemoteAddress().getAddress().getHostAddress();
        }

        private byte[] body() throws IOException {
            byte[] body = exchange.getRequestBody().readNBytes(MAX_BODY_BYTES + 1);
            if (body.length > MAX_BODY_BYTES) {
                throw new IllegalArgumentException("Request body is too large");
            }
            return body;
        }

        private Map<String, Object> json() throws IOException {
            String text = new String(body(), StandardCharsets.UTF_8);
            return text.isBlank() ? Map.of() : Json.map(MiniJsonParser.parse(text));
        }
    }

    private static Map<String, String> parseQuery(String raw) {
        Map<String, String> output = new LinkedHashMap<>();
        if (raw != null) {
            for (String pair : raw.split("&")) {
                String[] parts = pair.split("=", 2);
                output.put(URLDecoder.decode(parts[0], StandardCharsets.UTF_8),
                        parts.length > 1 ? URLDecoder.decode(parts[1], StandardCharsets.UTF_8) : "");
            }
        }
        return output;
    }
}
