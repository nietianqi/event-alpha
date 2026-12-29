package com.eventalpha.terms;

import com.eventalpha.billing.PlanTier;
import com.eventalpha.config.AppConfig;
import com.eventalpha.data.Json;
import com.eventalpha.data.source.EventClassifier;
import com.eventalpha.model.Classification;
import com.eventalpha.model.EventSignal;
import com.eventalpha.model.Market;
import com.eventalpha.model.RawDisclosure;
import com.eventalpha.prices.PriceStore;
import com.eventalpha.research.DealService;
import com.eventalpha.rules.DealChange;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** One deal from its announcement to its outcome, and what a reviewer may record. */
public final class DealChecks {
    private final List<EventSignal> events = new ArrayList<>();
    private Instant now = Instant.parse("2027-01-04T15:00:00Z");
    private final TermService terms;
    private final DealService deals;

    private DealChecks() throws IOException {
        Clock clock = new Clock() {
            @Override
            public ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(ZoneId zone) {
                return Clock.fixed(now, zone);
            }

            @Override
            public Instant instant() {
                return now;
            }
        };
        AppConfig config = AppConfig.of(Map.of(), Files.createTempDirectory("deals"));
        terms = new TermService(config, () -> events, clock);
        deals = new DealService(terms, new PriceStore(config), clock);
    }

    public static void run() throws IOException {
        stagesInRealWordings();
        new DealChecks().courseOfADeal();
        new DealChecks().corrections();
        new DealChecks().separateDeals();
        new DealChecks().freeReadersWait();
        new DealChecks().changesForAlerts();
        new DealChecks().datesAhead();
    }

    /** Short phrases from 8-K filings on sec.gov, 2025 and 2026. */
    private static void stagesInRealWordings() {
        stage("On the Closing Date, the Company completed the Merger.", "COMPLETED");
        stage("completed its previously announced merger", "COMPLETED");
        stage("The Merger became effective upon the issuance of a certificate of merger", "COMPLETED");
        stage("the Company became a wholly owned subsidiary of Parent", "COMPLETED");
        stage("Merger Sub completed its Merger with and into the Company", "COMPLETED");
        stage("the parties mutually agreed to terminate the Merger Agreement.", "TERMINATED");
        stage("terminated the Agreement and Plan of Merger dated August 19, 2026", "TERMINATED");
        stage("The expiration of the waiting period under the HSR Act satisfies one of the conditions to the closing of the Mergers.", "CLOSING");
        // Only possibilities.
        stage("may be terminated and abandoned before the First Parent Merger Effective Time", null);
        stage("either party may terminate the Merger Agreement if", null);
        stage("if the Merger Agreement is terminated in certain circumstances", null);
        stage("or if the Transactions are ultimately not consummated", null);
        stage("the fee is payable if the Company has terminated the Merger Agreement", null);
    }

    private static void stage(String text, String expected) {
        List<Map<String, Object>> found = DealStageExtractor.extract(List.of(new FilingDocument("8-K", "u", text)));
        equal(expected, found.isEmpty() ? null : found.get(0).get("status"), text);
    }

    private void courseOfADeal() {
        EventSignal offer = add("a", "SC TO-T", "2027-01-04T14:00:00Z");
        fails(() -> approve(offer, Map.of(), Map.of()), "a new deal needs a price");
        approve(offer, Map.of("CASH_PER_SHARE", 10, "UNAFFECTED_PRICE", 7, "TENDER_EXPIRY", "2027-02-01"), Map.of());
        equal("ANNOUNCED", open().get("status"), "a deal starts as announced");

        // A raise names only the new price; everything else stays in force with its own source.
        now = Instant.parse("2027-01-20T15:00:00Z");
        EventSignal raised = add("b", "SC TO-T/A", "2027-01-20T14:00:00Z");
        check(open().get("deal") == null && open().get("hold") != null, "no spread before the change is checked");
        fails(() -> approve(raised, Map.of(), Map.of()), "a later filing has to change something");
        fails(() -> approve(raised, Map.of(), Map.of("competing", true)), "a status needs a quote");
        approve(raised, Map.of("CASH_PER_SHARE", 12, "TENDER_EXPIRY", "2027-02-15"), Map.of("competing", true, "quote", "q"));
        Map<String, Object> row = open();
        equal(12.0, Json.map(row.get("deal")).get("offer"), "new price");
        equal(7.0, Json.map(row.get("deal")).get("breakPrice"), "old term kept");
        equal(1L, row.get("raises"), "one raise");
        equal(1L, row.get("extensions"), "one extension");
        Map<String, Object> step = steps(raised).get(1);
        equal(List.of("出现竞价", "提高报价", "延期"), step.get("labels"), "what happened");
        Map<String, Object> change = Json.maps(step.get("changes")).get(0);
        equal(10.0, change.get("from"), "value before");
        equal(12.0, change.get("to"), "value after");
        check(Json.map(change.get("source")).get("quote") != null && step.get("firstSeenAt") != null, "with quote and capture time");
        equal(TermService.Hold.SUPERSEDED, terms.published(offer).orElseThrow().hold(), "the first filing refers to the last");
        equal(1, terms.published(events, TermKind.DEAL).size(), "two filings, one deal in the statistics");
        equal(1, terms.firstApprovals(TermKind.DEAL).size(), "and one signal");

        // The expiry passes without news.
        now = Instant.parse("2027-02-15T23:00:00Z");
        equal("ANNOUNCED", open().get("status"), "still running on the last day in New York");
        now = Instant.parse("2027-02-17T15:00:00Z");
        equal("OVERDUE", open().get("status"), "waiting for the outcome");
        check(open().get("deal") == null, "without a spread");
        equal("overdue", terms.queue().get(0).get("reason"), "and the reviewer is asked");

        EventSignal done = add("c", "8-K", "2027-02-17T14:00:00Z");
        Map<String, Object> outcome = new HashMap<>(Map.of("status", "COMPLETED", "quote", "completed the Merger"));
        fails(() -> approve(done, Map.of(), outcome), "an outcome needs a date");
        outcome.put("effectiveDate", "2027-02-18");
        fails(() -> approve(done, Map.of(), outcome), "not in the future");
        outcome.put("effectiveDate", "2027-02-16");
        approve(done, Map.of(), outcome);
        equal(0, list("items").size(), "no open deal");
        Map<String, Object> end = Json.map(list("ended").get(0).get("outcome"));
        equal(43L, end.get("days"), "days from the announcement");
        equal(12.0, end.get("cash"), "price paid");
        equal(null, terms.published(done).orElseThrow().hold() == TermService.Hold.ENDED ? null : "open", "no more spreads");
        equal(3, steps(offer).size(), "every filing shows the whole course");
        check(terms.queue().stream().noneMatch(item -> List.of("changed", "overdue").contains(item.get("reason"))), "nothing left to check");
    }

    private void corrections() {
        EventSignal offer = add("a", "SC TO-T", "2027-01-04T14:00:00Z");
        approve(offer, Map.of("CASH_PER_SHARE", 10, "TENDER_EXPIRY", "2027-02-01"), Map.of());
        now = Instant.parse("2027-01-10T15:00:00Z");
        EventSignal letter = add("b", "425", "2027-01-10T14:00:00Z");
        Map<String, Object> item = terms.reviewItem(offer);
        equal(true, item.get("canConfirm"), "one click is enough when nothing changed");
        terms.confirm("r", offer, Map.of("reviewToken", item.get("reviewToken")));
        check(open().get("deal") != null, "the spread is back");

        EventSignal other = add("c", "425", "2027-01-10T14:30:00Z");
        check(open().get("deal") == null, "a further filing suspends it again");
        terms.reject("r", other, Map.of("reviewToken", terms.reviewItem(other).get("reviewToken")));
        check(open().get("deal") != null, "until it is found to change nothing");

        // Cash is replaced by shares.
        approve(letter, Map.of("EXCHANGE_RATIO", 0.5), Map.of("removed", List.of("CASH_PER_SHARE"), "quote", "q"));
        equal(List.of("对价变化"), steps(letter).get(1).get("labels"), "not comparable");
        fails(() -> approve(letter, Map.of(), Map.of("removed", List.of("CASH_PER_SHARE"), "quote", "q")), "a deal keeps a price");
        // The second decision was wrong: the deal falls back to what the first one says.
        terms.reject("r", letter, Map.of("reviewToken", terms.reviewItem(letter).get("reviewToken")));
        equal(1, steps(offer).size(), "one step left");
        equal(10.0, Json.map(open().get("deal")).get("offer"), "at the first price");

        // A revision of a filing that is not the last one also puts the deal on hold.
        now = Instant.parse("2027-01-11T15:00:00Z");
        EventSignal vote = add("d", "DEFM14A", "2027-01-11T14:00:00Z");
        approve(vote, Map.of(), Map.of("status", "APPROVAL", "quote", "special meeting"));
        equal("APPROVAL", open().get("status"), "waiting for the vote");
        events.set(events.indexOf(offer), event("a", "SC TO-T", "2027-01-04T14:00:00Z", "ACME", "h2"));
        check(open().get("deal") == null, "revised");
        equal(List.of("a"), terms.queue().stream().filter(entry -> "changed".equals(entry.get("reason")))
                .map(entry -> Json.map(entry.get("event")).get("id")).toList(), "the revised filing is the one to check");
    }

    private void separateDeals() {
        EventSignal first = add("a", "SC TO-T", "2027-01-04T14:00:00Z");
        approve(first, Map.of("CASH_PER_SHARE", 10), Map.of());
        now = Instant.parse("2027-01-10T15:00:00Z");
        EventSignal ended = add("b", "8-K", "2027-01-10T14:00:00Z");
        Map<String, Object> outcome = new HashMap<>(Map.of("status", "TERMINATED", "quote", "terminated", "effectiveDate", "2027-01-09"));
        fails(() -> approve(ended, Map.of(), outcome), "a termination needs a reason");
        outcome.put("reason", "REGULATORY");
        approve(ended, Map.of(), outcome);
        equal("未获监管批准", Json.map(list("ended").get(0).get("outcome")).get("reasonLabel"), "reason");

        now = Instant.parse("2027-01-20T15:00:00Z");
        EventSignal second = add("c", "SC TO-T", "2027-01-20T14:00:00Z");
        fails(() -> approve(second, Map.of("TENDER_EXPIRY", "2027-03-01"), Map.of()), "nothing carries over from an ended deal");
        approve(second, Map.of("CASH_PER_SHARE", 9), Map.of());
        equal(1, list("items").size(), "a new deal");
        equal(1, list("ended").size(), "next to the ended one");
        check(!list("items").get(0).get("dealId").equals(list("ended").get(0).get("dealId")), "with its own id");

        // Free readers: a decision on a filing inside the delay stays out.
        now = Instant.parse("2027-01-20T15:00:00Z");
        EventSignal fresh = add("d", "SC TO-T/A", "2027-01-20T14:55:00Z");
        approve(fresh, Map.of("CASH_PER_SHARE", 11), Map.of());
        equal(1L, list("items").get(0).get("raises"), "paid readers see it");
        List<EventSignal> visible = events.stream().filter(event -> event != fresh).toList();
        Map<String, Object> free = Json.maps(deals.list(visible, PlanTier.FREE).get("items")).get(0);
        equal(0L, free.get("raises"), "free readers not yet");
    }

    /** Reviewed content opens for the free plan 72 hours after its first approval, the pre-deal price never. */
    private void freeReadersWait() {
        EventSignal offer = add("a", "SC TO-T", "2027-01-04T14:00:00Z");
        approve(offer, Map.of("CASH_PER_SHARE", 10, "UNAFFECTED_PRICE", 7, "TENDER_EXPIRY", "2027-02-01"), Map.of());
        equal(List.of(), fields(offer, PlanTier.FREE), "nothing at first");
        equal(3, fields(offer, PlanTier.PRO).size(), "paid plans at once");
        Map<String, Object> metrics = Json.map(deals.describe(offer, PlanTier.FREE).get("deal"));
        equal(10.0, metrics.get("offer"), "the offer is free");
        equal("2027-02-01", metrics.get("endDate"), "and the end date");

        // Confirming, or approving again without a change, does not start the wait anew.
        now = Instant.parse("2027-01-06T15:00:00Z");
        approve(offer, Map.of("CASH_PER_SHARE", 11, "UNAFFECTED_PRICE", 7, "TENDER_EXPIRY", "2027-02-01"), Map.of());
        now = Instant.parse("2027-01-07T14:59:59Z");
        equal(List.of(), fields(offer, PlanTier.FREE), "one second early");
        now = Instant.parse("2027-01-07T15:00:00Z");
        equal(List.of("TENDER_EXPIRY"), fields(offer, PlanTier.FREE), "the corrected price waits on its own");
        equal("2027-01-09T15:00:00Z", deals.describe(offer, PlanTier.FREE).get("opensAt"), "until then");
        now = Instant.parse("2027-01-09T15:00:00Z");
        equal(List.of("CASH_PER_SHARE", "TENDER_EXPIRY"), fields(offer, PlanTier.FREE), "all but the pre-deal price");
        equal(null, deals.describe(offer, PlanTier.FREE).get("opensAt"), "nothing left to wait for");
        equal(true, deals.describe(offer, PlanTier.FREE).get("locked"), "yet not everything is free");

        EventSignal raised = add("b", "SC TO-T/A", "2027-01-09T14:00:00Z");
        approve(raised, Map.of("CASH_PER_SHARE", 12, "UNAFFECTED_PRICE", 6), Map.of("competing", true, "quote", "rival"));
        Map<String, Object> step = freeStep(raised);
        equal(List.of("出现竞价", "提高报价"), step.get("labels"), "what happened is free");
        check(Json.maps(step.get("changes")).isEmpty() && step.get("source") == null, "the values and quotes follow later");
        now = Instant.parse("2027-01-12T15:00:00Z");
        step = freeStep(raised);
        equal(List.of("CASH_PER_SHARE"), Json.maps(step.get("changes")).stream().map(item -> item.get("field")).toList(), "after 72 hours");
        equal("rival", Json.map(step.get("source")).get("quote"), "with the quote");
    }

    /** What a mail about a raise, an extension and a termination says. */
    private void changesForAlerts() {
        EventSignal offer = add("a", "SC TO-T", "2027-01-04T14:00:00Z");
        approve(offer, Map.of("CASH_PER_SHARE", 10, "TENDER_EXPIRY", "2027-02-01"), Map.of());
        equal(List.of(), deals.changes(), "a new deal is not a change");
        now = Instant.parse("2027-01-20T15:00:00Z");
        EventSignal raised = add("b", "SC TO-T/A", "2027-01-20T14:00:00Z");
        equal(List.of(), deals.changes(), "nothing before the review");
        approve(raised, Map.of("CASH_PER_SHARE", 12, "TENDER_EXPIRY", "2027-02-15"), Map.of());
        DealChange change = deals.changes().get(0);
        equal(List.of("提高报价", "延期"), change.labels(), "labels");
        String text = String.join("\n", change.details());
        check(text.contains("每股现金对价：10 → 12") && text.contains("要约截止日：2027-02-01 → 2027-02-15") && text.contains("“q”"), text);
        equal(now, change.at(), "when it was approved");
        check(!change.correction(), "first version");

        // Confirming tells nothing new, a corrected value does.
        now = Instant.parse("2027-01-21T15:00:00Z");
        add("c", "425", "2027-01-21T14:00:00Z");
        terms.confirm("r", raised, Map.of("reviewToken", terms.reviewItem(raised).get("reviewToken")));
        equal(List.of(change.key()), deals.changes().stream().map(DealChange::key).toList(), "no second mail");
        equal(change.at(), deals.changes().get(0).at(), "at the old time");
        approve(raised, Map.of("CASH_PER_SHARE", 13, "TENDER_EXPIRY", "2027-02-15"), Map.of());
        DealChange corrected = deals.changes().get(0);
        check(!corrected.key().equals(change.key()) && corrected.correction(), "a correction is told");

        EventSignal vote = add("d", "DEFM14A", "2027-01-21T14:30:00Z");
        Map<String, Object> ended = Map.of("status", "TERMINATED", "quote", "terminated", "effectiveDate", "2027-01-21", "reason", "REGULATORY");
        approve(vote, Map.of(), ended);
        DealChange end = deals.changes().get(1);
        equal(List.of("状态：已终止，日期 2027-01-21，原因：未获监管批准", "状态原文：“terminated”"), end.details(), "termination");
    }

    private void datesAhead() {
        EventSignal offer = add("a", "SC TO-T", "2027-01-04T14:00:00Z");
        approve(offer, Map.of("CASH_PER_SHARE", 10, "TENDER_EXPIRY", "2027-02-01", "OUTSIDE_DATE", "2027-06-30"), Map.of());
        equal(List.of("TENDER_EXPIRY", "OUTSIDE_DATE"), dates(events, PlanTier.PRO), "in order");
        equal(List.of("TENDER_EXPIRY"), dates(events, PlanTier.FREE), "the outside date follows after 72 hours");
        equal(List.of(), dates(List.of(), PlanTier.FREE), "nothing about a filing that is still delayed");
        Map<String, Object> item = Json.maps(deals.deadlines(events, PlanTier.PRO, event -> "ACME".equals(event.ticker())).get("items")).get(0);
        check("2027-02-01".equals(item.get("date")) && Boolean.TRUE.equals(item.get("watched")) && "US".equals(item.get("market")), "for the filters");
        now = Instant.parse("2027-01-07T15:00:00Z");
        equal(2, dates(events, PlanTier.FREE).size(), "now");
        EventSignal news = add("b", "SC TO-T/A", "2027-01-07T14:00:00Z");
        equal(List.of(), dates(events, PlanTier.PRO), "none while the dates are being checked");
        equal(1, deals.deadlines(events, PlanTier.PRO, event -> false).get("onHold"), "which is said");
        approve(news, Map.of(), Map.of("status", "TERMINATED", "quote", "q", "effectiveDate", "2027-01-07", "reason", "MUTUAL"));
        equal(List.of(), dates(events, PlanTier.PRO), "an ended deal has no dates ahead");
        equal(0, deals.deadlines(events, PlanTier.PRO, event -> false).get("onHold"), "and is not waiting");
    }

    private List<Object> dates(List<EventSignal> visible, PlanTier tier) {
        return Json.maps(deals.deadlines(visible, tier, event -> false).get("items")).stream().map(item -> item.get("field")).toList();
    }

    private Map<String, Object> freeStep(EventSignal event) {
        return Json.maps(deals.progress(event, events, PlanTier.FREE).get("steps")).get(1);
    }

    private List<Object> fields(EventSignal event, PlanTier tier) {
        return Json.maps(deals.describe(event, tier).get("fields")).stream().map(item -> item.get("field")).toList();
    }

    private Map<String, Object> open() {
        equal(1, list("items").size(), "one open deal");
        return list("items").get(0);
    }

    private List<Map<String, Object>> list(String name) {
        return Json.maps(deals.list(events, PlanTier.PRO).get(name));
    }

    private List<Map<String, Object>> steps(EventSignal event) {
        return Json.maps(deals.progress(event, events, PlanTier.PRO).get("steps"));
    }

    private void approve(EventSignal event, Map<String, Object> fields, Map<String, Object> progress) {
        terms.approve("r", event, Map.of("kind", "DEAL", "reviewToken", terms.reviewItem(event).get("reviewToken"), "progress", progress,
                "fields", fields.entrySet().stream().map(item -> Map.of("field", item.getKey(), "value", item.getValue(), "quote", "q")).toList()));
    }

    private EventSignal add(String id, String form, String at) {
        EventSignal event = event(id, form, at, "ACME", "h1");
        events.add(event);
        return event;
    }

    private static EventSignal event(String id, String form, String at, String ticker, String hash) {
        Instant time = Instant.parse(at);
        RawDisclosure raw = new RawDisclosure("sec", Market.US, id + "|1234", ticker, "Acme", form, "", time, "SEC EDGAR",
                "https://www.sec.gov/x/" + id + "-index.htm", form, form.startsWith("8-K") ? List.of("8.01") : List.of(), "");
        Classification classification = EventClassifier.classify(raw);
        return new EventSignal(id, raw, classification, EventClassifier.score(classification), 1, time, EventSignal.BASIS_LIVE,
                time, "first_seen", hash);
    }

    private static void fails(Runnable action, String message) {
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError(message);
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void equal(Object expected, Object actual, String message) {
        Object left = expected instanceof Number number ? number.doubleValue() : expected;
        Object right = actual instanceof Number number ? number.doubleValue() : actual;
        if (!Objects.equals(left, right)) {
            throw new AssertionError(message + ": expected " + expected + " but was " + actual);
        }
    }
}
