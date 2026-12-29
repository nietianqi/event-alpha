package com.eventalpha;

import com.eventalpha.alerts.OperationChecks;
import com.eventalpha.api.EventAlphaServer;
import com.eventalpha.api.JsonUtil;
import com.eventalpha.config.AppConfig;
import com.eventalpha.data.Json;
import com.eventalpha.data.source.CollectorChecks;
import com.eventalpha.data.source.MiniJsonParser;
import com.eventalpha.research.ResearchChecks;
import com.eventalpha.terms.DealChecks;
import com.eventalpha.terms.TermExtractorChecks;
import com.eventalpha.web.PublicSiteChecks;
import com.sun.net.httpserver.HttpServer;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Runs the real server against local stand-ins for SEC, Stripe and a mail server, with a clock the tests
 * can move. No test library is needed: run test.ps1 or test.sh.
 */
public final class BackendTests {
    private static final String WEBHOOK_SECRET = "whsec_test";
    private static final String API_KEY = "test-key-that-is-long-enough-0001";
    private static final String PASSWORD = "correct horse";

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-28T12:00:00Z"));
    private final HttpClient http = HttpClient.newHttpClient();
    private final Path storage;
    private final FakeSec sec = new FakeSec();
    private final FakeStripe stripe = new FakeStripe();
    private final FakeMail mail = new FakeMail();
    private EventAlphaServer server;

    private BackendTests(Path storage) throws IOException {
        this.storage = storage;
    }

    @FunctionalInterface
    private interface Test {
        void run() throws Exception;
    }

    public static void main(String[] args) throws Exception {
        TermExtractorChecks.run();
        ResearchChecks.run();
        DealChecks.run();
        System.out.println("PASS  条款抽取、交易归并和结果、价差公式、历史表现口径");
        CollectorChecks.run();
        System.out.println("PASS  采集：翻页失败后重试、每日索引回补、巨潮补采");
        PublicSiteChecks.run();
        System.out.println("PASS  公开页面：免费版延迟和历史、数据源授权、收录范围、转义");
        OperationChecks.run();
        System.out.println("PASS  运营：超过 500 条命中全部发信、14 天验收、收款前的数据源授权");
        BackendTests tests = new BackendTests(Files.createTempDirectory("event-alpha-test"));
        Map<String, Test> cases = new LinkedHashMap<>();
        cases.put("免费版延迟 15 分钟，付费字段不下发", tests::freeDelay);
        cases.put("公告修订保留全部版本和首次采集时间", tests::revisionHistory);
        cases.put("邮件验证码注册，密码和登录令牌不明文保存", tests::registration);
        cases.put("付费接口不接受游客、免费用户和错误密钥", tests::paidEndpointsAreClosed);
        cases.put("未签名、签名错误或过期的回调不能开通", tests::forgedWebhook);
        cases.put("付款后开通，重复回调不重复延长", tests::payment);
        cases.put("提醒规则：命中、数量上限、只能操作自己的", tests::ruleOwnershipAndLimits);
        cases.put("提前续费顺延到期日，到期自动降级", tests::renewalAndExpiry);
        cases.put("全额退款立即降级，部分退款保留", tests::refund);
        cases.put("不同套餐依次使用，低级套餐的时间不会被吃掉", tests::plansDoNotOverlap);
        cases.put("金额不符或已过期的订单不开通", tests::wrongAmount);
        cases.put("条款复核后才发布，附原文位置，免费版不下发", tests::termReview);
        cases.put("价差用已授权行情计算，缺失项列明", tests::dealSpread);
        cases.put("公告修订或有新条款时暂停价差，旧页面不能提交", tests::termRevision);
        cases.put("后续公告没有提取出新价格时也暂停价差", tests::unrecognisedPriceChange);
        cases.put("交易结果核对后移到已结束，多份公告归为一笔", tests::dealOutcome);
        cases.put("提取条款期间的人工决定不会被覆盖", tests::reviewDuringExtraction);
        cases.put("即时邮件只发一次并记录延迟，可退订", tests::instantMail);
        cases.put("每日汇总免费可用，到点发送一次", tests::digestMail);
        cases.put("分类抽查和运行记录只对复核人员开放", tests::auditAndOperations);
        cases.put("重启后数据仍在，写了一半的末行可恢复", tests::restart);
        cases.put("登录多次失败后锁定", tests::loginLock);
        cases.put("数据源故障不影响已有事件", tests::sourceFailure);

        int failed = 0;
        tests.startServer();
        try {
            for (Map.Entry<String, Test> entry : cases.entrySet()) {
                try {
                    entry.getValue().run();
                    System.out.println("PASS  " + entry.getKey());
                } catch (Exception | AssertionError error) {
                    failed++;
                    System.out.println("FAIL  " + entry.getKey());
                    error.printStackTrace(System.out);
                }
            }
        } finally {
            tests.server.stop();
        }
        System.out.println(cases.size() - failed + "/" + cases.size() + " passed");
        System.exit(failed == 0 ? 0 : 1);
    }

    private void startServer() throws Exception {
        Map<String, String> settings = new HashMap<>();
        settings.put("EVENT_ALPHA_COLLECTORS", "sec");
        settings.put("EVENT_ALPHA_SEC_CONTACT", "Test Co test@example.com");
        settings.put("EVENT_ALPHA_SEC_BASE_URL", sec.url());
        settings.put("EVENT_ALPHA_INGEST_INTERVAL_SEC", "15");
        settings.put("EVENT_ALPHA_PRO_KEYS", API_KEY + ":desk");
        settings.put("STRIPE_SECRET_KEY", "sk_test");
        settings.put("STRIPE_WEBHOOK_SECRET", WEBHOOK_SECRET);
        settings.put("STRIPE_API_BASE", stripe.url());
        settings.put("EVENT_ALPHA_SMTP_HOST", "127.0.0.1");
        settings.put("EVENT_ALPHA_SMTP_PORT", String.valueOf(mail.port()));
        settings.put("EVENT_ALPHA_SMTP_SECURITY", "none");
        settings.put("EVENT_ALPHA_SMTP_FROM", "noreply@example.com");
        settings.put("EVENT_ALPHA_ADMIN_KEY", "admin-key");
        settings.put("EVENT_ALPHA_REVIEWERS", "reviewer@example.com");
        settings.put("EVENT_ALPHA_PRICE_SOURCE", "Test prices");
        server = new EventAlphaServer(0, AppConfig.of(settings, storage), clock);
        long before = sec.completedRuns;
        server.start();
        await(() -> sec.completedRuns > before && eventCount() > 0);
    }

    private void restartServer() throws Exception {
        server.stop();
        startServer();
    }

    private long eventCount() throws Exception {
        return Json.longValue(Json.map(get("/api/v1/ingestion/status", null).get("history")).get("eventCount"), 0);
    }

    // --- Cases -------------------------------------------------------------------------------------------

    private void freeDelay() throws Exception {
        Map<String, Object> free = get("/api/events", null);
        equal(1L, free.get("total"), "guests see only the event older than 15 minutes");
        Map<String, Object> card = Json.maps(free.get("items")).get(0);
        equal("ACME", card.get("ticker"), "ticker comes from SEC's company list");
        equal("2026-12-28T11:00:00Z", card.get("publishedAt"), "the real publication time is kept");
        equal(true, Json.map(card.get("score")).get("locked"), "score parts are locked");
        equal(null, Json.map(card.get("score")).get("impact"), "score parts are not sent");

        Map<String, Object> paid = json(send("GET", "/api/v1/pro/events", null, Map.of("X-API-Key", API_KEY)));
        equal(2L, paid.get("total"), "a paid key sees the new event at once");
        String fresh = Json.maps(paid.get("items")).get(0).get("id").toString();
        equal(404, send("GET", "/api/events/" + fresh, null, Map.of()).statusCode(), "guests cannot open it by id");
        clock.advance(Duration.ofMinutes(15));
        equal(200, send("GET", "/api/events/" + fresh, null, Map.of()).statusCode(), "guests see it after the delay");
    }

    private void revisionHistory() throws Exception {
        String id = Json.maps(get("/api/events?query=acme", null).get("items")).get(0).get("id").toString();
        String firstSeen = get("/api/events/" + id, null).get("firstSeenAt").toString();
        sec.acmeItem = "Item 2.01: Completion of Acquisition or Disposition of Assets";
        clock.advance(Duration.ofMinutes(5));
        restartServer();
        await(() -> Json.integer(get("/api/events/" + id, null).get("version"), 0) == 2);
        Map<String, Object> current = get("/api/events/" + id, null);
        equal(firstSeen, current.get("firstSeenAt"), "a revision keeps the first capture time");
        equal(403, send("GET", "/api/events/" + id + "/versions", null, Map.of()).statusCode(), "guests cannot read revisions");
        String token = login("rev@example.com");
        pay(token, "pro", "monthly");
        List<Map<String, Object>> versions = Json.maps(get("/api/events/" + id + "/versions", token).get("items"));
        equal(2, versions.size(), "both versions are readable");
        check(versions.get(0).get("eventType").toString().contains("1.01"), "the original text is unchanged");
    }

    private void registration() throws Exception {
        equal(200, post("/api/auth/send-code", null, Map.of("email", "a@example.com")).statusCode(), "code sent");
        equal(429, post("/api/auth/send-code", null, Map.of("email", "a@example.com")).statusCode(), "cooldown");
        String wrong = "000000".equals(mail.lastCode) ? "111111" : "000000";
        equal(400, post("/api/auth/register", null,
                Map.of("email", "a@example.com", "code", wrong, "password", PASSWORD)).statusCode(), "wrong code");
        HttpResponse<String> registered = post("/api/auth/register", null,
                Map.of("email", "a@example.com", "code", mail.lastCode, "password", PASSWORD));
        equal(200, registered.statusCode(), "registered with the mailed code");
        String token = json(registered).get("token").toString();
        equal("free", Json.map(get("/api/auth/me", token).get("user")).get("plan"), "new accounts are free");
        check(!Files.readString(storage.resolve("users.db.json")).contains(PASSWORD), "no plain password on disk");
        check(!Files.readString(storage.resolve("sessions.db.json")).contains(token), "no usable token on disk");
        post("/api/auth/logout", token, Map.of());
        equal(401, send("GET", "/api/auth/me", null, bearer(token)).statusCode(), "logout ends the session");
    }

    private void paidEndpointsAreClosed() throws Exception {
        String free = login("free@example.com");
        equal(401, send("GET", "/api/v1/pro/events", null, Map.of()).statusCode(), "guest");
        equal(403, send("GET", "/api/v1/pro/events", null, bearer(free)).statusCode(), "free user");
        equal(401, send("GET", "/api/v1/pro/events", null, Map.of("X-API-Key", "demo-pro-key")).statusCode(), "old demo key");
        equal(403, send("GET", "/api/events/export", null, bearer(free)).statusCode(), "export");
        equal(404, post("/api/auth/plan", free, Map.of("plan", "pro")).statusCode(), "self-service plan change is gone");
        equal(404, post("/api/v1/billing/checkout/confirm", free, Map.of()).statusCode(), "self-confirmed payment is gone");
        equal(401, send("GET", "/api/v1/metrics/funnel", null, bearer(free)).statusCode(), "operator report");
        equal(200, send("GET", "/api/v1/metrics/funnel", null, Map.of("X-Admin-Key", "admin-key")).statusCode(), "operator");
    }

    private void forgedWebhook() throws Exception {
        String token = login("forged@example.com");
        Map<String, Object> order = checkout(token, "pro", "monthly");
        String event = completed(order, 9900);
        long now = clock.instant().getEpochSecond();
        equal(401, webhook(event, null), "no signature");
        equal(401, webhook(event, "t=" + now + ",v1=" + hmac(now, event, "other")), "wrong secret");
        equal(401, webhook(event + " ", "t=" + now + ",v1=" + hmac(now, event, WEBHOOK_SECRET)), "changed body");
        equal(401, webhook(event, "t=" + (now - 600) + ",v1=" + hmac(now - 600, event, WEBHOOK_SECRET)), "replayed late");
        equal("free", plan(token), "still free");
        equal(200, webhook(event, "t=" + now + ",v1=00,v1=" + hmac(now, event, WEBHOOK_SECRET)),
                "any valid v1 is accepted, as during secret rotation");
        equal("pro", plan(token), "active");
    }

    private void payment() throws Exception {
        String token = login("buyer@example.com");
        equal(400, post("/api/v1/billing/checkout/start", token, Map.of("plan", "free", "cycle", "monthly")).statusCode(), "free");
        Map<String, Object> order = checkout(token, "pro", "yearly");
        equal(799L, order.get("amountCny"), "yearly price");
        equal("79900", stripe.lastForm.get("line_items[0][price_data][unit_amount]"), "amount sent to Stripe");
        equal(order.get("orderId"), checkout(token, "pro", "yearly").get("orderId"), "a second click reuses the open order");
        deliver(completed(order, 79900));
        String expiry = Json.map(get("/api/auth/me", token).get("user")).get("planExpiresAt").toString();
        deliver(completed(order, 79900));
        equal(expiry, Json.map(get("/api/auth/me", token).get("user")).get("planExpiresAt"), "a repeated event changes nothing");
        equal(clock.instant().atZone(ZoneOffset.UTC).plusMonths(12).toInstant().toString(), expiry, "12 months");
        equal(200, send("GET", "/api/events/export", null, bearer(token)).statusCode(), "export is open");
        equal(null, Json.map(Json.maps(get("/api/events", token).get("items")).get(0).get("score")).get("locked"), "full score");
    }

    private void ruleOwnershipAndLimits() throws Exception {
        String alice = login("alice@example.com");
        String bob = login("bob@example.com");
        equal(401, post("/api/v1/alerts/rules", null, Map.of("market", "US")).statusCode(), "guests cannot save rules");
        Map<String, Object> saved = json(post("/api/v1/alerts/rules", alice, Map.of("market", "US", "threshold", 0)));
        String ruleId = Json.maps(saved.get("items")).get(0).get("id").toString();
        post("/api/v1/alerts/rules/delete", bob, Map.of("id", ruleId));
        equal(1, Json.maps(get("/api/v1/alerts/rules", alice).get("items")).size(), "another user cannot delete it");
        equal(0, Json.maps(get("/api/v1/alerts/rules?userId=alice", bob).get("items")).size(), "or read it");

        Map<String, Object> notifications = get("/api/v1/notifications", alice);
        equal(2L, notifications.get("total"), "both events match");
        equal(2L, get("/api/v1/notifications", alice).get("total"), "reading again does not duplicate");
        String first = Json.maps(notifications.get("items")).get(0).get("id").toString();
        post("/api/v1/notifications/read", alice, Map.of("id", first));
        equal(1L, get("/api/v1/notifications", alice).get("unreadCount"), "one is read");
        equal(0L, get("/api/v1/notifications", bob).get("total"), "notifications are private");

        equal(200, post("/api/v1/watchlist/rules", alice, Map.of("market", "US", "ticker", "acme")).statusCode(), "watch");
        Map<String, Object> watch = Json.maps(get("/api/v1/watchlist/rules", alice).get("items")).get(0);
        equal("ACME", watch.get("ticker"), "ticker is normalised");
        equal(1L, watch.get("eventCount"), "its event is linked");
        equal(200, post("/api/v1/watchlist/rules", alice, Map.of("market", "JP", "ticker", "7203")).statusCode(), "third");
        equal(403, post("/api/v1/alerts/rules", alice, Map.of("market", "CN")).statusCode(), "the free limit is three");
        equal(400, post("/api/v1/watchlist/rules", bob, Map.of("market", "US", "ticker", "<b>")).statusCode(), "bad ticker");
    }

    private void renewalAndExpiry() throws Exception {
        String token = login("renew@example.com");
        Instant start = clock.instant();
        pay(token, "pro", "monthly");
        clock.advance(Duration.ofDays(2));
        pay(token, "pro", "monthly");
        equal(start.atZone(ZoneOffset.UTC).plusMonths(2).toInstant().toString(),
                Json.map(get("/api/auth/me", token).get("user")).get("planExpiresAt"), "the second month follows the first");
        for (int index = 0; index < 5; index++) {
            post("/api/v1/alerts/rules", token, Map.of("market", "US", "keyword", "k" + index));
        }
        clock.advance(Duration.ofDays(70));
        String again = relogin("renew@example.com");
        equal("free", plan(again), "expired plans fall back to free");
        equal(403, send("GET", "/api/events/export", null, bearer(again)).statusCode(), "paid endpoints close");
        List<Map<String, Object>> rules = Json.maps(get("/api/v1/alerts/rules", again).get("items"));
        equal(5, rules.size(), "rules are kept");
        equal(2L, rules.stream().filter(rule -> Json.bool(rule.get("overLimit"), false)).count(), "extra rules are paused");
        clock.advance(Duration.ofDays(-72));
    }

    private void refund() throws Exception {
        String token = login("refund@example.com");
        Map<String, Object> order = pay(token, "desk", "monthly");
        equal("desk", plan(token), "active");
        deliver(refunded(order, 50000));
        equal("desk", plan(token), "a partial refund keeps the plan");
        deliver(refunded(order, 99900));
        equal("free", plan(token), "a full refund ends it");
        deliver(completed(order, 99900));
        equal("free", plan(token), "a late payment event does not reopen it");
    }

    private void plansDoNotOverlap() throws Exception {
        Instant start = clock.instant();
        String token = login("queue@example.com");
        Instant deskStart = clock.instant();
        Map<String, Object> desk = pay(token, "desk", "yearly");
        clock.advance(Duration.ofDays(1));
        Map<String, Object> pro = pay(token, "pro", "monthly");
        Instant deskEnd = deskStart.atZone(ZoneOffset.UTC).plusMonths(12).toInstant();
        Map<String, Object> user = Json.map(get("/api/auth/me", token).get("user"));
        equal("desk", user.get("plan"), "the higher plan runs first");
        equal(deskEnd.toString(), user.get("planExpiresAt"), "for its full year");
        equal("pro", user.get("nextPlan"), "Pro waits");
        equal(deskEnd.atZone(ZoneOffset.UTC).plusMonths(1).toInstant().toString(), user.get("nextPlanExpiresAt"), "with its full month");
        Map<String, Object> order = Json.maps(get("/api/v1/billing/orders", token).get("items")).stream()
                .filter(item -> pro.get("orderId").equals(item.get("orderId"))).findFirst().orElseThrow();
        equal(deskEnd.toString(), order.get("periodStart"), "the order shows when it starts");

        clock.advance(Duration.between(clock.instant(), deskEnd.plusSeconds(86_400)));
        String later = relogin("queue@example.com");
        equal("pro", plan(later), "Pro starts when Desk ends");

        // A refund of the running plan starts the waiting one at once, even much later.
        clock.advance(Duration.between(clock.instant(), start.plus(Duration.ofDays(60))));
        deliver(refunded(desk, 999_000));
        String refunded = relogin("queue@example.com");
        equal("pro", plan(refunded), "the paid month is still there");
        String expiry = Json.map(get("/api/auth/me", refunded).get("user")).get("planExpiresAt").toString();
        clock.advance(Duration.ofDays(5));
        deliver(refunded(desk, 999_000));
        equal(expiry, Json.map(get("/api/auth/me", refunded).get("user")).get("planExpiresAt"), "a repeated refund changes nothing");

        String upgrade = login("upgrade@example.com");
        Instant proStart = clock.instant();
        pay(upgrade, "pro", "monthly");
        clock.advance(Duration.ofDays(10));
        upgrade = relogin("upgrade@example.com");
        Instant upgraded = clock.instant();
        pay(upgrade, "desk", "monthly");
        user = Json.map(get("/api/auth/me", upgrade).get("user"));
        equal("desk", user.get("plan"), "an upgrade works at once");
        Duration left = Duration.between(upgraded, proStart.atZone(ZoneOffset.UTC).plusMonths(1).toInstant());
        equal(upgraded.atZone(ZoneOffset.UTC).plusMonths(1).toInstant().plus(left).toString(), user.get("nextPlanExpiresAt"),
                "the unused Pro days follow");
        clock.advance(Duration.between(clock.instant(), start));
    }

    private void wrongAmount() throws Exception {
        String token = login("amount@example.com");
        deliver(completed(checkout(token, "pro", "monthly"), 100));
        equal("free", plan(token), "wrong amount");
        Map<String, Object> order = checkout(token, "desk", "monthly");
        deliver(event("checkout.session.expired", session(order, 99900, "unpaid")));
        equal("free", plan(token), "expired checkout");
    }

    private void restart() throws Exception {
        String token = login("restart@example.com");
        pay(token, "pro", "monthly");
        long events = eventCount();
        server.stop();
        Files.writeString(storage.resolve("event_history.jsonl"), "{\"id\":\"half", StandardOpenOption.APPEND);
        startServer();
        equal("pro", plan(token), "account, session and order survive");
        equal(events, eventCount(), "all complete events survive");
        try (var files = Files.list(storage)) {
            check(files.anyMatch(file -> file.getFileName().toString().contains(".partial-")), "the broken tail is kept aside");
        }
    }

    private void loginLock() throws Exception {
        login("lock@example.com");
        for (int index = 0; index < 8; index++) {
            equal(401, post("/api/auth/login", null, Map.of("email", "lock@example.com", "password", "no")).statusCode(), "wrong");
        }
        equal(429, post("/api/auth/login", null, Map.of("email", "lock@example.com", "password", PASSWORD)).statusCode(), "locked");
        clock.advance(Duration.ofMinutes(16));
        relogin("lock@example.com");
    }

    private void sourceFailure() throws Exception {
        long events = eventCount();
        sec.failing = true;
        String token = login("ops@example.com");
        server.stop();
        startServer();
        await(() -> "error".equals(Json.maps(get("/api/v1/ingestion/status", token).get("sources")).get(0).get("status")));
        equal(events, eventCount(), "events are untouched");
    }

    private String acmeId() throws Exception {
        return Json.maps(get("/api/events?query=acme", null).get("items")).get(0).get("id").toString();
    }

    private void termReview() throws Exception {
        String reviewer = login("reviewer@example.com");
        String other = login("nosy@example.com");
        equal(403, send("GET", "/api/v1/review/terms", null, bearer(other)).statusCode(), "only reviewers");
        String id = acmeId();
        await(() -> queued(reviewer, id) != null && "extracted".equals(queued(reviewer, id).get("reason")));
        equal(null, get("/api/events/" + id, null).get("terms"), "nothing is public before review");

        List<Map<String, Object>> candidates = Json.maps(queued(reviewer, id).get("candidates"));
        Map<String, Object> cash = candidates.stream().filter(item -> "CASH_PER_SHARE".equals(item.get("field"))).findFirst().orElseThrow();
        equal(10L, cash.get("value"), "offer price");
        check(cash.get("url").toString().endsWith("/ex99.htm"), "the quote links to its exhibit");
        List<Map<String, Object>> chosen = candidates.stream()
                .filter(item -> List.of("CASH_PER_SHARE", "UNAFFECTED_PRICE", "EXPECTED_CLOSE").contains(item.get("field"))).toList();
        equal(3, chosen.size(), "all three terms are found");
        equal(400, post("/api/v1/review/terms", reviewer, Map.of("eventId", id, "reviewToken", token(reviewer, id),
                "decision", "approve", "kind", "DEAL", "fields", List.of(Map.of("field", "CASH_PER_SHARE", "value", 10)))).statusCode(), "a value needs a quote");
        equal(200, post("/api/v1/review/terms", reviewer, Map.of("eventId", id, "reviewToken", token(reviewer, id),
                "decision", "approve", "kind", "DEAL", "fields", chosen)).statusCode(), "approved");
        equal(null, queued(reviewer, id), "it leaves the queue");

        Map<String, Object> free = Json.map(get("/api/events/" + id, null).get("terms"));
        equal(true, free.get("locked"), "free readers see that terms exist");
        equal(0, Json.maps(free.get("fields")).size(), "but not the terms for the first 72 hours");
        check(free.get("opensAt") != null, "and when they open");
        Map<String, Object> dates = Json.map(get("/api/calendar", null).get("deadlines"));
        equal(List.of("EXPECTED_CLOSE"), Json.maps(dates.get("items")).stream().map(item -> item.get("field")).toList(), "the closing date is in the calendar");
    }

    private Map<String, Object> queued(String token, String id) throws Exception {
        return Json.maps(get("/api/v1/review/terms", token).get("items")).stream()
                .filter(item -> id.equals(Json.map(item.get("event")).get("id"))).findFirst().orElse(null);
    }

    private Object token(String reviewer, String id) throws Exception {
        return queued(reviewer, id).get("reviewToken");
    }

    private int approve(String reviewer, String id, Object token, int cash) throws Exception {
        return post("/api/v1/review/terms", reviewer, Map.of("eventId", id, "reviewToken", token, "decision", "approve",
                "kind", "DEAL", "fields", List.of(Map.of("field", "CASH_PER_SHARE", "value", cash, "quote", "per share in cash"))))
                .statusCode();
    }

    private void termRevision() throws Exception {
        String reader = login("holder@example.com");
        pay(reader, "pro", "monthly");
        String reviewer = relogin("reviewer@example.com");
        String id = acmeId();
        String path = "/api/events/" + id;

        // The filing is revised after the approval, while its review page is open.
        sec.acmeItem = "Item 1.01: Entry into a Material Definitive Agreement";
        restartServer();
        await(() -> queued(reviewer, id) != null);
        equal("changed", queued(reviewer, id).get("reason"), "it is back in the queue");
        Object openPage = token(reviewer, id);
        Map<String, Object> terms = Json.map(get(path, reader).get("terms"));
        check(terms.get("hold") != null && terms.get("deal") == null, "no spread from the old terms");
        equal(0, Json.maps(terms.get("fields")).size(), "nor the old terms themselves");
        equal(1, Json.maps(get("/api/v1/deals", reader).get("items")).size(), "the deal stays in the list");
        equal(0, spreads(reader).size(), "without a spread");
        check(Json.maps(get("/api/v1/deals", reader).get("items")).get(0).get("hold") != null, "which says so");

        sec.acmeItem = "Item 1.01: Entry into a Material Definitive Agreement (revised)";
        restartServer();
        await(() -> !openPage.equals(token(reviewer, id)));
        equal(409, approve(reviewer, id, openPage, 10), "the page of the previous version cannot approve this one");
        equal(200, approve(reviewer, id, token(reviewer, id), 10), "the current one can");
        equal(1, spreads(reader).size(), "the spread is back");

        // An amendment is a separate filing at the SEC.
        String at = clock.instant().minusSeconds(3600).toString();
        sec.extra = sec.entry("8-K/A", "Acme Corp", 1234, 4, "Item 1.01: Entry into a Material Definitive Agreement", at);
        restartServer();
        await(() -> queued(reviewer, id) != null);
        equal(1, Json.maps(queued(reviewer, id).get("followUps")).size(), "the reviewer sees the amendment");
        equal(0, spreads(reader).size(), "an amendment suspends the spread");
        String amended = Json.maps(get("/api/events?query=acme", reader).get("items")).stream().map(item -> item.get("id").toString())
                .filter(item -> !item.equals(id)).findFirst().orElseThrow();
        restartServer(); // Filings are read right after a start and then once a minute.
        await(() -> queued(reviewer, amended) != null);
        equal(200, approve(reviewer, amended, token(reviewer, amended), 12), "the new price is approved");
        List<Map<String, Object>> deals = spreads(reader);
        equal(1, deals.size(), "one deal for the company");
        equal(12L, Json.map(deals.get(0).get("deal")).get("offer"), "at the new price");
        equal(null, queued(reviewer, id), "the old terms need no further review");
        equal(null, Json.map(get(path, reader).get("terms")).get("deal"), "and no longer have a spread");
    }

    /** The new price is written in a way the extractor does not know, so only the later filing itself is a hint. */
    private void unrecognisedPriceChange() throws Exception {
        String reviewer = relogin("reviewer@example.com");
        String reader = relogin("holder@example.com");
        String deal = spreads(reader).get(0).get("eventId").toString();
        String later = clock.instant().minusSeconds(1800).toString();

        // An unrelated 8-K suspends the spread only until it has been read.
        sec.extra += sec.entry("8-K", "Acme Corp", 1234, 6, "Item 8.01: Other Events", later);
        collectAndRead(reader, "-000006");
        await(() -> spreads(reader).size() == 1);
        equal(null, queued(reviewer, deal), "an unrelated filing needs no review");

        sec.extra += sec.entry("8-K", "Acme Corp", 1234, 7, "Item 8.01: Other Events", later);
        collectAndRead(reader, "-000007");
        await(() -> spreads(reader).isEmpty() && queued(reviewer, deal) != null);
        Thread.sleep(2000); // It stays suspended once the filing has been read.
        equal(0, spreads(reader).size(), "no spread although no new price was found");
        equal(1, Json.maps(queued(reviewer, deal).get("followUps")).size(), "the reviewer is pointed to the filing");
        equal(200, approve(reviewer, deal, token(reviewer, deal), 12), "the reviewer confirms the terms");
        equal(1, spreads(reader).size(), "and the spread is back");
    }

    private List<Map<String, Object>> spreads(String token) throws Exception {
        return Json.maps(get("/api/v1/deals", token).get("items")).stream().filter(item -> item.get("deal") != null).toList();
    }

    /** From the last approved terms to the outcome, through the API. */
    private void dealOutcome() throws Exception {
        String reviewer = relogin("reviewer@example.com");
        String reader = relogin("holder@example.com");
        String deal = spreads(reader).get(0).get("eventId").toString();
        sec.extra += sec.entry("8-K", "Acme Corp", 1234, 8, "Item 5.01: Changes in Control of Registrant",
                clock.instant().minusSeconds(1200).toString());
        collectAndRead(reader, "-000008");
        await(() -> !Json.maps(Json.map(get("/api/v1/review/terms?eventId=" + eventOf(reader, "-000008"), reviewer)
                .get("opened")).get("stages")).isEmpty());
        String last = eventOf(reader, "-000008");
        Map<String, Object> opened = Json.map(get("/api/v1/review/terms?eventId=" + last, reviewer).get("opened"));
        Map<String, Object> stage = Json.maps(opened.get("stages")).get(0);
        equal("COMPLETED", stage.get("status"), "the filing suggests the outcome");
        equal("ANNOUNCED", Json.map(opened.get("deal")).get("status"), "of the open deal");
        Map<String, Object> progress = new HashMap<>(stage);
        Map<String, Object> body = new HashMap<>(Map.of("eventId", last, "reviewToken", opened.get("reviewToken"),
                "decision", "approve", "kind", "DEAL", "fields", List.of(), "progress", progress));
        equal(400, post("/api/v1/review/terms", reviewer, body).statusCode(), "an outcome needs its date");
        progress.put("effectiveDate", clock.instant().atZone(ZoneOffset.UTC).toLocalDate().toString());
        equal(200, post("/api/v1/review/terms", reviewer, body).statusCode(), "confirmed by the reviewer");
        equal(409, post("/api/v1/review/terms", reviewer, body).statusCode(), "once");

        Map<String, Object> list = get("/api/v1/deals", reader);
        equal(0, Json.maps(list.get("items")).size(), "no longer open");
        Map<String, Object> ended = Json.maps(list.get("ended")).get(0);
        equal("COMPLETED", ended.get("status"), "but among the ended deals");
        equal(12L, Json.map(ended.get("outcome")).get("cash"), "with what was paid");
        equal(12L, Json.map(Json.maps(get("/api/v1/deals", null).get("ended")).get(0).get("outcome")).get("cash"), "for everyone");
        Map<String, Object> course = Json.map(get("/api/events/" + deal, reader).get("dealProgress"));
        equal(3, Json.maps(course.get("steps")).size(), "every reviewed filing is part of one deal");
        check(Json.maps(Json.map(get("/api/events/" + deal, null).get("dealProgress")).get("steps")).stream()
                .allMatch(step -> Json.maps(step.get("changes")).isEmpty() && step.get("source") == null),
                "values and quotes are not sent to free readers yet");
    }

    private String eventOf(String token, String accession) throws Exception {
        return Json.maps(get("/api/events?query=acme", token).get("items")).stream()
                .filter(item -> item.get("sourceUrl").toString().contains(accession)).findFirst().orElseThrow().get("id").toString();
    }

    /** Filings are read right after a start and then once a minute, so the second start reads what the first collected. */
    private void collectAndRead(String reader, String accession) throws Exception {
        restartServer();
        await(() -> Json.maps(get("/api/events?query=acme", reader).get("items")).stream()
                .anyMatch(item -> item.get("sourceUrl").toString().contains(accession)));
        restartServer();
    }

    private void reviewDuringExtraction() throws Exception {
        String reviewer = relogin("reviewer@example.com");
        CountDownLatch release = new CountDownLatch(1);
        sec.slowFiling = release;
        sec.extra += sec.entry("8-K", "Slowco Inc", 3456, 5, "Item 5.01: Changes in Control of Registrant",
                clock.instant().minusSeconds(3600).toString());
        restartServer();
        await(() -> !Json.maps(get("/api/events?query=slowco", null).get("items")).isEmpty());
        String id = Json.maps(get("/api/events?query=slowco", null).get("items")).get(0).get("id").toString();
        restartServer();
        await(() -> sec.slowRequests > 0);
        equal("manual", queued(reviewer, id).get("reason"), "the filing is still being read");
        equal(200, approve(reviewer, id, token(reviewer, id), 33), "a person decides first");
        release.countDown();
        await(() -> Files.readString(storage.resolve("terms.db.json")).contains("44.00"));
        equal(null, queued(reviewer, id), "the decision stands after the proposals arrive");
        String reader = relogin("arb@example.com");
        Map<String, Object> terms = Json.map(get("/api/events/" + id, reader).get("terms"));
        equal(33L, Json.maps(terms.get("fields")).get(0).get("value"), "with the reviewer's value");
    }

    private void dealSpread() throws Exception {
        String token = login("arb@example.com");
        pay(token, "pro", "monthly");
        String path = "/api/events/" + acmeId();
        Map<String, Object> deal = Json.map(Json.map(get(path, token).get("terms")).get("deal"));
        equal(null, deal.get("gross"), "no price, no spread");
        check(Json.strings(deal.get("missing")).contains("目标公司行情"), "the gap is named");

        Path folder = Files.createDirectories(storage.resolve("prices").resolve("US"));
        String today = clock.instant().atZone(ZoneOffset.UTC).toLocalDate().toString();
        Files.writeString(folder.resolve("ACME.csv"), "date,open,close\n" + today + ",9.5,9.6\n");
        deal = Json.map(Json.map(get(path, token).get("terms")).get("deal"));
        near(0.0416667, deal.get("gross"), "gross spread");
        near(2.6 / 3, deal.get("breakEven"), "break-even probability");
        Map<String, Object> free = Json.map(Json.map(get(path, null).get("terms")).get("deal"));
        near(0.0416667, free.get("gross"), "free readers see the gross spread");
        near(10, free.get("offer"), "the offer");
        check(free.get("endDate") != null && free.get("annualized") != null, "the end date and the annualised return");
        check(!free.containsKey("breakEven") && !free.containsKey("breakPrice"), "but not the break-even probability");
        check(!Json.strings(free.get("missing")).contains("公告前股价"), "nor a hint about its input");
        equal(1, Json.maps(get("/api/v1/deals", token).get("items")).size(), "the deal is listed");
    }

    private void instantMail() throws Exception {
        String token = login("mail@example.com");
        equal(403, post("/api/v1/email/settings", token, Map.of("instant", true)).statusCode(), "instant mail is paid");
        pay(token, "pro", "monthly");
        equal(200, post("/api/v1/email/settings", token, Map.of("instant", true)).statusCode(), "turned on");
        post("/api/v1/alerts/rules", token, Map.of("market", "US", "keyword", "newco", "threshold", 0));
        long before = mail.count;
        sec.newcoAt = clock.instant().minusSeconds(120);
        restartServer();
        await(() -> mail.count == before + 1);
        check(mail.lastBody.contains("Newco") && mail.lastBody.contains("-index.htm"), "links to the original");
        await(() -> Files.exists(storage.resolve("email_deliveries.jsonl")));
        restartServer();
        Thread.sleep(2500);
        equal(before + 1, mail.count, "a restart does not send it again");

        Map<String, Object> report = Json.map(get("/api/v1/review/operations", relogin("reviewer@example.com")).get("mail"));
        equal(1L, report.get("sent"), "delivery is recorded");
        equal(120L, report.get("publishedToSentP50"), "latency from publication");

        Matcher link = Pattern.compile("unsubscribe\\?token=(\\w+)").matcher(mail.lastBody);
        check(link.find(), "the mail has an unsubscribe link");
        equal(200, post("/api/v1/email/unsubscribe", null, Map.of("token", link.group(1))).statusCode(), "unsubscribe without login");
        equal(false, get("/api/v1/email/settings", token).get("instant"), "it is off");
        equal(400, post("/api/v1/email/unsubscribe", null, Map.of("token", "x")).statusCode(), "unknown link");
    }

    private void digestMail() throws Exception {
        String token = login("digest@example.com");
        equal(200, post("/api/v1/email/settings", token, Map.of("digest", true)).statusCode(), "free users can have it");
        post("/api/v1/alerts/rules", token, Map.of("market", "US", "keyword", "newco", "threshold", 0));
        clock.advance(Duration.ofMinutes(20));
        equal(1L, get("/api/v1/notifications", token).get("total"), "one trigger");
        long before = mail.count;
        restartServer();
        Thread.sleep(2000);
        equal(before, mail.count, "nothing on the day it was turned on");
        clock.advance(Duration.ofHours(16));
        restartServer();
        await(() -> mail.count == before + 1);
        check(mail.lastBody.contains("Newco"), "it lists the trigger");
        restartServer();
        Thread.sleep(2000);
        equal(before + 1, mail.count, "once a day");
    }

    private void auditAndOperations() throws Exception {
        String reviewer = relogin("reviewer@example.com");
        equal(401, send("GET", "/api/v1/review/audit", null, Map.of()).statusCode(), "guests");
        Map<String, Object> report = json(post("/api/v1/review/audit/start", reviewer, Map.of("go", true)));
        List<Map<String, Object>> items = Json.maps(report.get("items"));
        check(!items.isEmpty(), "a sample is drawn");
        report = json(post("/api/v1/review/audit", reviewer, Map.of("eventId", items.get(0).get("eventId"), "verdict", "correct")));
        near(1.0, report.get("accuracy"), "accuracy of what was judged");
        equal(1, Json.maps(get("/api/v1/review/operations", reviewer).get("sources")).size(), "one source is tracked");
    }

    // --- Helpers -----------------------------------------------------------------------------------------

    private String login(String email) throws Exception {
        clock.advance(Duration.ofSeconds(1));
        equal(200, post("/api/auth/send-code", null, Map.of("email", email)).statusCode(), "send code to " + email);
        HttpResponse<String> response = post("/api/auth/register", null,
                Map.of("email", email, "code", mail.lastCode, "password", PASSWORD));
        equal(200, response.statusCode(), "register " + email);
        return json(response).get("token").toString();
    }

    private String relogin(String email) throws Exception {
        HttpResponse<String> response = post("/api/auth/login", null, Map.of("email", email, "password", PASSWORD));
        equal(200, response.statusCode(), "login " + email);
        return json(response).get("token").toString();
    }

    private String plan(String token) throws Exception {
        return Json.map(get("/api/auth/me", token).get("user")).get("plan").toString();
    }

    private Map<String, Object> checkout(String token, String plan, String cycle) throws Exception {
        HttpResponse<String> response = post("/api/v1/billing/checkout/start", token, Map.of("plan", plan, "cycle", cycle));
        equal(200, response.statusCode(), "checkout");
        return json(response);
    }

    private Map<String, Object> pay(String token, String plan, String cycle) throws Exception {
        Map<String, Object> order = checkout(token, plan, cycle);
        deliver(completed(order, Json.longValue(order.get("amountCny"), 0) * 100));
        return order;
    }

    private static String completed(Map<String, Object> order, long amount) {
        return event("checkout.session.completed", session(order, amount, "paid"));
    }

    private static Map<String, Object> session(Map<String, Object> order, long amount, String status) {
        return Map.of("metadata", Map.of("order_id", order.get("orderId")), "payment_intent", "pi_" + order.get("orderId"),
                "payment_status", status, "amount_total", amount, "currency", "cny");
    }

    private static String refunded(Map<String, Object> order, long amount) {
        return event("charge.refunded", Map.of("payment_intent", "pi_" + order.get("orderId"), "amount_refunded", amount));
    }

    private static String event(String type, Map<String, Object> object) {
        return JsonUtil.toJson(Map.of("type", type, "data", Map.of("object", object)));
    }

    private void deliver(String event) throws Exception {
        long now = clock.instant().getEpochSecond();
        equal(200, webhook(event, "t=" + now + ",v1=" + hmac(now, event, WEBHOOK_SECRET)), "webhook accepted");
    }

    private int webhook(String body, String signature) throws Exception {
        return send("POST", "/api/v1/billing/webhook/stripe", body,
                signature == null ? Map.of() : Map.of("Stripe-Signature", signature)).statusCode();
    }

    private static String hmac(long timestamp, String body, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal((timestamp + "." + body).getBytes(StandardCharsets.UTF_8)));
    }

    private static Map<String, String> bearer(String token) {
        return token == null ? Map.of() : Map.of("Authorization", "Bearer " + token);
    }

    private Map<String, Object> get(String path, String token) throws Exception {
        HttpResponse<String> response = send("GET", path, null, bearer(token));
        equal(200, response.statusCode(), path + " " + response.body());
        return json(response);
    }

    private HttpResponse<String> post(String path, String token, Map<String, Object> body) throws Exception {
        return send("POST", path, JsonUtil.toJson(body), bearer(token));
    }

    private HttpResponse<String> send(String method, String path, String body, Map<String, String> headers) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + server.port() + path))
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        headers.forEach(request::header);
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private static Map<String, Object> json(HttpResponse<String> response) {
        return Json.map(MiniJsonParser.parse(response.body()));
    }

    private static void equal(Object expected, Object actual, String message) {
        Object left = expected instanceof Number number ? number.longValue() : expected;
        Object right = actual instanceof Number number ? number.longValue() : actual;
        if (left == null ? right != null : !left.equals(right)) {
            throw new AssertionError(message + ": expected " + expected + " but was " + actual);
        }
    }

    private static void near(double expected, Object actual, String message) {
        if (!(actual instanceof Number number) || Math.abs(number.doubleValue() - expected) > 1e-6) {
            throw new AssertionError(message + ": expected " + expected + " but was " + actual);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    @FunctionalInterface
    private interface Condition {
        boolean holds() throws Exception;
    }

    private static void await(Condition condition) throws Exception {
        long deadline = System.currentTimeMillis() + 15_000;
        while (!condition.holds()) {
            if (System.currentTimeMillis() > deadline) {
                throw new AssertionError("timed out");
            }
            Thread.sleep(50);
        }
    }

    private static final class MutableClock extends Clock {
        private volatile Instant now;

        private MutableClock(Instant now) {
            this.now = now;
        }

        private void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }

    // --- Stand-ins for outside services ------------------------------------------------------------------

    private static HttpServer localServer() throws IOException {
        return HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    }

    private static final class FakeSec {
        private final HttpServer http = localServer();
        private volatile String acmeItem = "Item 1.01: Entry into a Material Definitive Agreement";
        private volatile boolean failing;
        private volatile String extra = "";
        private volatile CountDownLatch slowFiling;
        private volatile int slowRequests;
        private volatile Instant newcoAt;
        private volatile long completedRuns;

        private FakeSec() throws IOException {
            http.setExecutor(Executors.newCachedThreadPool(task -> {
                Thread thread = new Thread(task);
                thread.setDaemon(true);
                return thread;
            }));
            http.createContext("/", exchange -> {
                String target = exchange.getRequestURI().toString();
                byte[] body = (target.contains("company_tickers") ? tickers()
                        : target.endsWith("index.json") ? "{\"directory\":{\"item\":[{\"name\":\"company.idx\"}]}}"
                        : target.endsWith(".txt") ? filing(target) : feed(target)).getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(failing ? 503 : 200, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
                if (target.endsWith("type=25-NSE")) {
                    completedRuns++;
                }
            });
            http.start();
        }

        private String url() {
            return "http://127.0.0.1:" + http.getAddress().getPort();
        }

        private static String tickers() {
            return "{\"0\":{\"cik_str\":1234,\"ticker\":\"ACME\",\"title\":\"Acme\"}}";
        }

        private String feed(String target) {
            String entries = !target.endsWith("8-K") ? ""
                    : extra + entry("Acme Corp", 1234, 1, acmeItem, "2026-12-28T06:00:00-05:00")
                    + entry("Fresh Inc", 5678, 2, "Item 2.02: Results of Operations", "2026-12-28T06:55:00-05:00")
                    + (newcoAt == null ? "" : entry("Newco Ltd", 9012, 3, "Item 5.01: Changes in Control of Registrant", newcoAt + ""));
            return "<?xml version=\"1.0\"?><feed xmlns=\"http://www.w3.org/2005/Atom\">" + entries + "</feed>";
        }

        private String filing(String target) {
            if (target.contains("/3456/")) {
                slowRequests++;
                try {
                    slowFiling.await();
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                }
                return "<DOCUMENT><TYPE>8-K\n<FILENAME>a.htm\n<TEXT>Holders will receive $44.00 per share in cash.</TEXT></DOCUMENT>";
            }
            if (target.endsWith("-000006.txt")) {
                return "<DOCUMENT><TYPE>8-K\n<FILENAME>a.htm\n<TEXT>The company opened a new office.</TEXT></DOCUMENT>";
            }
            if (target.endsWith("-000007.txt")) {
                return "<DOCUMENT><TYPE>8-K\n<FILENAME>a.htm\n<TEXT>The parties amended the merger agreement and the "
                        + "consideration is now fifteen dollars.</TEXT></DOCUMENT>";
            }
            if (target.endsWith("-000008.txt")) {
                return "<DOCUMENT><TYPE>8-K\n<FILENAME>a.htm\n<TEXT>On the Closing Date, the Company completed the Merger."
                        + "</TEXT></DOCUMENT>";
            }
            return !target.contains("/1234/") ? "<DOCUMENT><TYPE>8-K\n<FILENAME>a.htm\n<TEXT>Nothing here.</TEXT></DOCUMENT>"
                    : "<DOCUMENT>\n<TYPE>8-K\n<FILENAME>form8k.htm\n<TEXT><p>See the press release.</p></TEXT>\n</DOCUMENT>\n"
                    + "<DOCUMENT>\n<TYPE>EX-99.1\n<FILENAME>ex99.htm\n<TEXT><p>Holders will receive <b>$10.00</b>&nbsp;per share in cash, "
                    + "a premium to the closing price of $7.00 per share on December 23, 2026. The transaction is expected to close "
                    + "in the first quarter of 2027.</p></TEXT>\n</DOCUMENT>";
        }

        private String entry(String company, int cik, int number, String item, String updated) {
            return entry("8-K", company, cik, number, item, updated);
        }

        private String entry(String form, String company, int cik, int number, String item, String updated) {
            return "<entry><title>" + form + " - " + company + " (000000" + cik + ") (Filer)</title>"
                    + "<link href=\"" + url() + "/Archives/edgar/data/" + cik + "/00000000002600000" + number
                    + "/0000000000-26-00000" + number + "-index.htm\"/>"
                    + "<summary type=\"html\">&lt;br&gt;" + item + "\n</summary><updated>" + updated + "</updated></entry>";
        }
    }

    private static final class FakeStripe {
        private final HttpServer http = localServer();
        private volatile Map<String, String> lastForm = Map.of();

        private FakeStripe() throws IOException {
            http.createContext("/v1/checkout/sessions", exchange -> {
                Map<String, String> form = new HashMap<>();
                String raw = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                for (String pair : raw.split("&")) {
                    String[] parts = pair.split("=", 2);
                    form.put(URLDecoder.decode(parts[0], StandardCharsets.UTF_8), URLDecoder.decode(parts[1], StandardCharsets.UTF_8));
                }
                lastForm = form;
                byte[] body = "{\"id\":\"cs_1\",\"url\":\"https://checkout.stripe.com/c/pay/cs_1\"}".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
            http.start();
        }

        private String url() {
            return "http://127.0.0.1:" + http.getAddress().getPort();
        }
    }

    /** Accepts one message per connection and remembers the six-digit code in its base64 body. */
    private static final class FakeMail {
        private static final Pattern CODE = Pattern.compile("\\d{6}");
        private final ServerSocket socket = new ServerSocket(0);
        private volatile String lastCode = "";
        private volatile String lastBody = "";
        private volatile long count;

        private FakeMail() throws IOException {
            Thread thread = new Thread(() -> {
                while (true) {
                    try (Socket client = socket.accept()) {
                        serve(client);
                    } catch (IOException exception) {
                        System.err.println("fake mail: " + exception.getMessage());
                    }
                }
            });
            thread.setDaemon(true);
            thread.start();
        }

        private int port() {
            return socket.getLocalPort();
        }

        private void serve(Socket client) throws IOException {
            BufferedReader reader = new BufferedReader(new InputStreamReader(client.getInputStream(), StandardCharsets.US_ASCII));
            reply(client, "220 ready");
            String line;
            while ((line = reader.readLine()) != null && !line.equals("QUIT")) {
                if (!line.equals("DATA")) {
                    reply(client, "250 ok");
                    continue;
                }
                reply(client, "354 go");
                StringBuilder body = new StringBuilder();
                boolean inBody = false;
                while (!(line = reader.readLine()).equals(".")) {
                    if (inBody) {
                        body.append(line);
                    }
                    inBody |= line.isEmpty();
                }
                lastBody = new String(Base64.getMimeDecoder().decode(body.toString()), StandardCharsets.UTF_8);
                count++;
                Matcher code = CODE.matcher(lastBody);
                lastCode = code.find() ? code.group() : "";
                reply(client, "250 queued");
            }
        }

        private static void reply(Socket client, String line) throws IOException {
            client.getOutputStream().write((line + "\r\n").getBytes(StandardCharsets.US_ASCII));
        }
    }
}
