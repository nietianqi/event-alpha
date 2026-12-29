package com.eventalpha.alerts;

import com.eventalpha.auth.MailSender;
import com.eventalpha.billing.PlanTier;
import com.eventalpha.billing.SourceLicences;
import com.eventalpha.config.AppConfig;
import com.eventalpha.data.PlatformService;
import com.eventalpha.data.store.EventHistoryStore;
import com.eventalpha.model.EventSignal;
import com.eventalpha.model.Market;
import com.eventalpha.model.RawDisclosure;
import com.eventalpha.ops.UptimeReport;
import com.eventalpha.rules.DealChange;
import com.eventalpha.rules.RuleService;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;

/** Alerts on a busy day, the 14-day check, and the licence check before real payments. */
public final class OperationChecks {
    private static final Instant NOW = Instant.parse("2026-12-28T12:00:00Z");

    private OperationChecks() {
    }

    public static void run() throws Exception {
        everyMatchIsMailed();
        dealChangesAreMailed();
        uptimeNeedsCleanRunsAndNewEvents();
        paymentsNeedLicensedSources();
    }

    private static void everyMatchIsMailed() throws Exception {
        Path storage = Files.createTempDirectory("event-alpha-alerts");
        List<RawDisclosure> filings = new ArrayList<>();
        for (int number = 0; number < 502; number++) {
            String accession = String.format("0000000000-26-%06d", number);
            filings.add(new RawDisclosure("sec", Market.US, accession + "|" + number, "T" + number, "Company " + number,
                    "8-K · Item 8.01 Other Events", "", NOW.minusSeconds(3600 + number), "SEC EDGAR",
                    "https://www.sec.gov/" + accession + "-index.htm", "8-K", List.of("8.01"), ""));
        }
        AppConfig config = AppConfig.of(Map.of("EVENT_ALPHA_COLLECTORS", "sec"), storage);
        try (EventHistoryStore store = new EventHistoryStore(storage, Clock.fixed(NOW, ZoneOffset.UTC))) {
            store.record(filings);
        }
        Clock clock = Clock.fixed(NOW.plusSeconds(60), ZoneOffset.UTC);
        try (PlatformService platform = new PlatformService(config, clock)) {
            RuleService rules = new RuleService(storage, platform, List::of, clock);
            rules.saveAlert("u1", PlanTier.PRO, Map.of("market", "US", "threshold", 0));
            Set<String> mailed = new HashSet<>();
            MailSender mail = (to, subject, body) ->
                    Pattern.compile("id=(us-\\w+)").matcher(body).results().forEach(match -> mailed.add(match.group(1)));
            // Turned on before the busy day.
            new EmailAlertService(config, mail, rules, platform, user -> PlanTier.PRO, user -> "u1@example.com",
                    Clock.fixed(NOW.minus(Duration.ofDays(1)), ZoneOffset.UTC)).save("u1", true, false);
            EmailAlertService alerts = new EmailAlertService(config, mail, rules, platform, user -> PlanTier.PRO,
                    user -> "u1@example.com", clock);
            equal(502, rules.unmailed("u1", PlanTier.PRO, NOW.minus(Duration.ofDays(1))).size(), "every match waits for mail");
            for (int round = 0; round < 10; round++) {
                alerts.deliverDue();
            }
            equal(502, mailed.size(), "every match is mailed");
            equal(0, rules.unmailed("u1", PlanTier.PRO, NOW.minus(Duration.ofDays(1))).size(), "once");
        }
    }

    /** A paid user who watches the target hears of a change once; the free plan and other stocks do not. */
    private static void dealChangesAreMailed() throws Exception {
        Path storage = Files.createTempDirectory("event-alpha-deal-alerts");
        AppConfig config = AppConfig.of(Map.of("EVENT_ALPHA_COLLECTORS", "sec"), storage);
        // The filing came long before the review.
        Instant filed = NOW.minus(Duration.ofDays(9));
        try (EventHistoryStore store = new EventHistoryStore(storage, Clock.fixed(filed, ZoneOffset.UTC))) {
            store.record(List.of(new RawDisclosure("sec", Market.US, "0000000000-26-000001|1", "ACME", "Acme", "SC TO-T/A", "", filed,
                    "SEC EDGAR", "https://www.sec.gov/0000000000-26-000001-index.htm", "SC TO-T/A", List.of(), "")));
        }
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        try (PlatformService platform = new PlatformService(config, clock)) {
            EventSignal event = platform.visibleEvents(PlanTier.PRO).get(0);
            List<DealChange> changes = new ArrayList<>(List.of(new DealChange(event, "k1", NOW.minusSeconds(60), List.of("提高报价"),
                    List.of("每股现金对价：10 → 12"), false)));
            RuleService rules = new RuleService(storage, platform, () -> changes, clock);
            rules.saveWatch("pro", PlanTier.PRO, Map.of("market", "US", "ticker", "ACME"));
            rules.saveWatch("other", PlanTier.PRO, Map.of("market", "US", "ticker", "OTHER"));
            rules.saveWatch("free", PlanTier.FREE, Map.of("market", "US", "ticker", "ACME"));
            List<String> mails = new ArrayList<>();
            Function<String, PlanTier> tiers = user -> "free".equals(user) ? PlanTier.FREE : PlanTier.PRO;
            MailSender mail = (to, subject, body) -> mails.add(to + "\n" + body);
            EmailAlertService early = new EmailAlertService(config, mail, rules, platform, tiers, user -> user + "@example.com",
                    Clock.fixed(NOW.minus(Duration.ofDays(1)), ZoneOffset.UTC));
            early.save("pro", true, false);
            early.save("other", true, false);
            early.save("free", false, true);
            EmailAlertService alerts = new EmailAlertService(config, mail, rules, platform, tiers, user -> user + "@example.com", clock);
            alerts.deliverDue();
            alerts.deliverDue();
            equal(1L, mails.stream().filter(text -> text.contains("10 → 12")).count(), "one mail with both values: " + mails);
            check(mails.stream().filter(text -> text.contains("10 → 12")).allMatch(text -> text.startsWith("pro@") && text.contains("变化：提高报价")),
                    "to the paid user who watches it");
            changes.set(0, new DealChange(event, "k2", NOW.minusSeconds(30), List.of("提高报价"), List.of("每股现金对价：10 → 13"), true));
            alerts.deliverDue();
            equal(1L, mails.stream().filter(text -> text.contains("10 → 13") && text.contains("更正")).count(), "a correction is mailed once more");
            check(rules.watched("pro", PlanTier.PRO).test(event) && !rules.watched("other", PlanTier.PRO).test(event), "watched stocks");
        }
    }

    private static void uptimeNeedsCleanRunsAndNewEvents() throws IOException {
        Map<String, Object> warned = uptime("warning", hour -> 0);
        equal(false, warned.get("passed"), "14 days of warnings do not pass");
        equal(0L, warned.get("continuousHours"), "a run with warnings is not a success");
        Map<String, Object> quiet = uptime("ok", hour -> 0);
        equal(false, quiet.get("passed"), "14 days without a single event do not pass");
        check((Long) quiet.get("continuousHours") >= 336, "although the source ran");
        equal(false, uptime("ok", hour -> hour < 5 * 24 ? 3 : 0).get("passed"), "events on five days are too few");
        equal(false, uptime("ok", hour -> hour < 8 * 24 ? 3 : 0).get("passed"), "nor may the last week be empty");
        equal(true, uptime("ok", hour -> hour % 24 == 3 ? 3 : 0).get("passed"), "clean runs with daily events pass");
    }

    private static Map<String, Object> uptime(String status, java.util.function.IntUnaryOperator added) throws IOException {
        Path storage = Files.createTempDirectory("event-alpha-uptime");
        StringBuilder log = new StringBuilder();
        for (int hour = 0; hour <= 15 * 24; hour++) {
            log.append("{\"at\":\"").append(NOW.minus(Duration.ofHours(15 * 24 - hour))).append("\",\"source\":\"sec\",\"status\":\"")
                    .append(status).append("\",\"added\":").append(added.applyAsInt(hour)).append("}\n");
        }
        Files.writeString(storage.resolve("ingestion_log.jsonl"), log);
        return UptimeReport.read(storage, List.of("sec"), Clock.fixed(NOW, ZoneOffset.UTC)).get(0);
    }

    private static void paymentsNeedLicensedSources() {
        String live = "sk_" + "live_x";
        check(refused(Map.of("STRIPE_SECRET_KEY", live)), "the default sources include unlicensed ones");
        check(refused(Map.of("STRIPE_SECRET_KEY", live, "EVENT_ALPHA_COLLECTORS", "sec,jpx,cninfo",
                "EVENT_ALPHA_LICENSED_SOURCES", "jpx")), "one licence does not cover the other source");
        check(!refused(Map.of("STRIPE_SECRET_KEY", live, "EVENT_ALPHA_COLLECTORS", "sec")), "SEC alone is fine");
        check(!refused(Map.of("STRIPE_SECRET_KEY", live, "EVENT_ALPHA_COLLECTORS", "sec,jpx",
                "EVENT_ALPHA_LICENSED_SOURCES", "jpx")), "a declared licence is accepted");
        check(!refused(Map.of("STRIPE_SECRET_KEY", "sk_test_x")), "test mode takes no money");
        check(!refused(Map.of()), "no payments, internal trial");
    }

    private static boolean refused(Map<String, String> settings) {
        try {
            SourceLicences.requireForPayments(AppConfig.of(settings, Path.of("unused")));
            return false;
        } catch (IllegalStateException exception) {
            return true;
        }
    }

    private static void equal(Object expected, Object actual, String message) {
        check(expected.equals(actual), message + ": expected " + expected + " but was " + actual);
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
