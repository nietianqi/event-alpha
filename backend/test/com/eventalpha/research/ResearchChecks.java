package com.eventalpha.research;

import com.eventalpha.billing.PlanTier;
import com.eventalpha.config.AppConfig;
import com.eventalpha.data.Json;
import com.eventalpha.data.source.EventClassifier;
import com.eventalpha.model.Classification;
import com.eventalpha.model.EventSignal;
import com.eventalpha.model.Market;
import com.eventalpha.model.RawDisclosure;
import com.eventalpha.prices.PriceStore;
import com.eventalpha.prices.PriceStore.Bar;
import com.eventalpha.terms.TermService;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public final class ResearchChecks {
    private static final LocalDate MONDAY = LocalDate.parse("2026-11-02");

    private ResearchChecks() {
    }

    public static void run() throws IOException {
        signalStartsWhenItWasAvailable();
        DealMetrics example = DealMetrics.of(9.6, 10.0, 7.0, 75L);
        near(0.0416667, example.gross());
        near(0.2027778, example.annualized());
        near(0.8666667, example.breakEven());
        check(DealMetrics.of(10.5, 10.0, 7.0, 75L).breakEven() == null, "no probability above the offer");
        check(DealMetrics.of(null, 10.0, 7.0, 75L).gross() == null, "no price, no spread");

        List<Bar> index = bars(40, 100, 0);
        List<Bar> stock = bars(40, 50, 1);
        // Tokyo: 08:00 is before the open, 10:00 and 16:00 are not.
        PerformanceService.Case early = evaluate("2026-11-01T23:00:00Z", index, stock);
        PerformanceService.Case intraday = evaluate("2026-11-02T01:00:00Z", index, stock);
        PerformanceService.Case late = evaluate("2026-11-02T07:00:00Z", index, stock);
        check(early.entryDate().equals(MONDAY), "an announcement before the open enters the same day");
        check(intraday.entryDate().equals(MONDAY.plusDays(1)), "intraday waits for the next open");
        check(late.entryDate().equals(MONDAY.plusDays(1)), "after the close waits for the next open");
        // Entry at 50 on day 0; the close n sessions later is 50 + n (the first session closes at 51).
        near(51 / 50.0 - 1 - 0.003, early.excess()[0]);
        near(53 / 50.0 - 1 - 0.003, early.excess()[1]);
        near(70 / 50.0 - 1 - 0.003, early.excess()[3]);

        PerformanceService.Case acquired = evaluate("2026-11-01T23:00:00Z", index, stock.subList(0, 5));
        check(acquired.seriesEnded(), "a stock that stops trading is marked");
        near(55 / 50.0 - 1 - 0.003, acquired.excess()[3]);
        check(evaluate("2026-11-01T23:00:00Z", index.subList(0, 5), stock).excess()[2] == null, "unfinished windows stay empty");
        check(evaluate("2026-11-01T23:00:00Z", index, List.of()) == null, "missing prices are not a zero return");

        List<PerformanceService.Case> few = new ArrayList<>();
        for (int count = 0; count < 29; count++) {
            few.add(early);
        }
        check(!PerformanceService.statistics(few).get(0).containsKey("winRate"), "29 cases show no win rate");
        few.add(acquired);
        check(PerformanceService.statistics(few).get(0).containsKey("winRate"), "30 cases do");
        double[] interval = Proportion.wilson95(90, 100);
        near(0.8256, Math.round(interval[0] * 10000) / 10000.0);
        near(0.9448, Math.round(interval[1] * 10000) / 10000.0);
    }

    /** Published on 1 December, approved on 28 December: the backtest may not trade on 1 December. */
    private static void signalStartsWhenItWasAvailable() throws IOException {
        Path storage = Files.createTempDirectory("event-alpha-performance");
        AppConfig config = AppConfig.of(Map.of("EVENT_ALPHA_PRICE_SOURCE", "Test prices"), storage);
        Path folder = Files.createDirectories(storage.resolve("prices").resolve("US"));
        StringBuilder csv = new StringBuilder("date,open,close\n");
        for (LocalDate day = LocalDate.parse("2026-11-30"); day.isBefore(LocalDate.parse("2027-02-01")); day = day.plusDays(1)) {
            csv.append(day).append(",10,10\n");
        }
        for (String name : List.of("ACME", "BUYB", "LATE", "_INDEX")) {
            Files.writeString(folder.resolve(name + ".csv"), csv);
        }

        Instant published = Instant.parse("2026-12-01T13:00:00Z");
        Instant approved = Instant.parse("2026-12-28T13:00:00Z");
        EventSignal deal = us("us-deal", "ACME", "SC TO-T", published, EventSignal.BASIS_LIVE, published, 1);
        EventSignal buyback = us("us-buyback", "BUYB", "SC TO-I", published, EventSignal.BASIS_LIVE, published.plusSeconds(60), 1);
        // Captured as something else, and only recognised as a buyback by a later version of the rules.
        EventSignal late = us("us-late", "LATE", "SC TO-I", published, EventSignal.BASIS_LIVE, approved, 2);
        EventSignal imported = us("us-old", "ACME", "SC TO-I", published, EventSignal.BASIS_LEGACY, published, 1);
        List<EventSignal> events = List.of(deal, buyback, late, imported);
        List<EventSignal> lateVersions = List.of(us("us-late", "LATE", "8-K", published, EventSignal.BASIS_LIVE, published, 1), late);

        TermService terms = new TermService(config, () -> events, Clock.fixed(approved, ZoneOffset.UTC));
        PerformanceService service = new PerformanceService(config, terms, new PriceStore(config),
                id -> "us-late".equals(id) ? lateVersions : List.of());
        check(entries(service, events, "DEAL", "signal").isEmpty(), "nothing before the review");
        Object token = terms.queue().stream().filter(item -> "us-deal".equals(Json.map(item.get("event")).get("id")))
                .findFirst().orElseThrow().get("reviewToken");
        terms.approve("r", deal, Map.of("kind", "DEAL", "reviewToken", token,
                "fields", List.of(Map.of("field", "CASH_PER_SHARE", "value", 10, "quote", "$10.00 per share"))));

        check(entries(service, events, "DEAL", "signal").equals(Map.of("us-deal", "2026-12-28")), "the signal starts at the approval");
        check(entries(service, events, "DEAL", "reaction").equals(Map.of("us-deal", "2026-12-01")), "the reaction at the announcement");
        check(entries(service, events, "BUYBACK", "signal").equals(Map.of("us-buyback", "2026-12-01", "us-late", "2026-12-28")),
                "a classified event starts with the first version that qualified; imported events are left out");
        Map<String, Object> group = group(service, events, "BUYBACK");
        check(Long.valueOf(1).equals(group.get("importedEvents")), "but counted");
    }

    private static Map<String, Object> group(PerformanceService service, List<EventSignal> events, String kind) {
        return Json.maps(service.report(events, PlanTier.PRO).get("groups")).stream()
                .filter(item -> kind.equals(item.get("kind"))).findFirst().orElse(Map.of());
    }

    private static Map<Object, Object> entries(PerformanceService service, List<EventSignal> events, String kind, String view) {
        return Json.maps(Json.map(group(service, events, kind).get(view)).get("cases")).stream()
                .collect(Collectors.toMap(item -> item.get("eventId"), item -> item.get("entryDate")));
    }

    private static EventSignal us(String id, String ticker, String form, Instant publishedAt, String basis, Instant recordedAt, int version) {
        RawDisclosure raw = new RawDisclosure("sec", Market.US, id + "|" + ticker.hashCode() + id.length(), ticker, ticker, form, "",
                publishedAt, "SEC EDGAR", "https://www.sec.gov/x/" + id + "-index.htm", form, List.of(), "");
        Classification classification = EventClassifier.classify(raw);
        return new EventSignal(id, raw, classification, EventClassifier.score(classification), version, publishedAt, basis,
                recordedAt, "first_seen", "h-" + id);
    }

    /** Weekend-free daily bars. With a step the close rises by one each session and opens at the previous close. */
    private static List<Bar> bars(int count, double start, double step) {
        List<Bar> output = new ArrayList<>();
        for (int day = 0; day < count; day++) {
            output.add(new Bar(MONDAY.plusDays(day), start + day * step, start + (day + 1) * step));
        }
        return output;
    }

    private static PerformanceService.Case evaluate(String publishedAt, List<Bar> index, List<Bar> stock) {
        RawDisclosure raw = new RawDisclosure("jpx", Market.JP, "k", "1000", "Test", "Acquisition of own shares", "",
                Instant.parse(publishedAt), "JPX TDnet", "https://example.com/a.pdf", "", List.of(), "");
        Classification classification = EventClassifier.classify(raw);
        EventSignal event = new EventSignal("jp-1", raw, classification, EventClassifier.score(classification), 1,
                raw.publishedAt(), EventSignal.BASIS_LIVE, raw.publishedAt(), "first_seen", "h");
        return PerformanceService.evaluate(new PerformanceService.Start(event, event.publishedAt()), index, stock, 30);
    }

    private static void near(double expected, Double actual) {
        check(actual != null && Math.abs(actual - expected) < 1e-6, "expected " + expected + " but was " + actual);
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
