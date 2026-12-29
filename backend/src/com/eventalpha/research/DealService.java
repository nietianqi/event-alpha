package com.eventalpha.research;

import com.eventalpha.billing.PlanTier;
import com.eventalpha.data.Json;
import com.eventalpha.data.store.Hashes;
import com.eventalpha.model.EventSignal;
import com.eventalpha.model.Market;
import com.eventalpha.prices.PriceStore;
import com.eventalpha.rules.DealChange;
import com.eventalpha.terms.Deal;
import com.eventalpha.terms.DealEndReason;
import com.eventalpha.terms.DealStatus;
import com.eventalpha.terms.TermField;
import com.eventalpha.terms.TermKind;
import com.eventalpha.terms.TermService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Joins approved terms with licensed prices. What is missing is listed, never estimated. */
public final class DealService {
    private static final int MAX_PRICE_AGE_DAYS = 7;

    private final TermService terms;
    private final PriceStore prices;
    private final Clock clock;
    private Changes changes;

    private record Changes(long decisions, List<DealChange> items) {
    }

    public DealService(TermService terms, PriceStore prices, Clock clock) {
        this.terms = terms;
        this.prices = prices;
        this.clock = clock;
    }

    /** Terms section of an event page, or null when nothing has been approved. */
    public Map<String, Object> describe(EventSignal event, PlanTier tier) {
        return terms.published(event).map(published -> describe(published, tier)).orElse(null);
    }

    private Map<String, Object> describe(TermService.Published published, PlanTier tier) {
        Map<String, Object> output = new LinkedHashMap<>();
        output.put("kind", published.kind().name());
        output.put("kindLabel", published.kind().label());
        output.put("reviewedAt", published.reviewedAt().toString());
        output.put("hold", published.hold() == null ? null : published.hold().message());
        boolean readable = published.hold() == null || published.hold().termsReadable();
        List<Map<String, Object>> fields = readable ? published.fields() : List.of();
        output.put("fieldCount", published.fields().size());
        output.put("fields", fields.stream().filter(item -> open(item, tier)).toList());
        output.put("locked", fields.stream().anyMatch(item -> !open(item, tier)));
        output.put("opensAt", opensAt(fields, tier));
        if (published.kind() == TermKind.DEAL && published.hold() == null) {
            output.put("deal", metrics(published, tier));
        }
        return output;
    }

    /** The price a failed deal would fall back to stays with paid plans, like the break-even probability. */
    private static boolean paidOnly(Map<String, Object> item) {
        return TermField.UNAFFECTED_PRICE.name().equals(item.get("field"));
    }

    private static Instant opensAt(Map<String, Object> item, PlanTier tier) {
        return Json.instant(item.get("approvedAt")).plus(tier.termsDelay());
    }

    /** Whether the plan may read a reviewed value or status together with its quote. */
    private boolean open(Map<String, Object> item, PlanTier tier) {
        return tier.paid() || !paidOnly(item) && !opensAt(item, tier).isAfter(clock.instant());
    }

    /** When the last of these items opens for the plan; null when nothing is waiting. */
    private String opensAt(List<Map<String, Object>> items, PlanTier tier) {
        return items.stream().filter(item -> !paidOnly(item) && !open(item, tier)).map(item -> opensAt(item, tier))
                .max(Comparator.naturalOrder()).map(Instant::toString).orElse(null);
    }

    /**
     * Every deal with a visible filing. A deal stays in the list when its expected end has passed or its terms
     * are being checked; it only moves to the ended ones once a reviewer has confirmed the outcome.
     */
    public Map<String, Object> list(List<EventSignal> visible, PlanTier tier) {
        Map<String, EventSignal> byId = visible.stream().collect(Collectors.toMap(EventSignal::id, event -> event));
        List<Map<String, Object>> open = new ArrayList<>();
        List<Map<String, Object>> ended = new ArrayList<>();
        for (TermService.DealView view : terms.deals(newest(tier))) {
            // Links lead to the last reviewed filing the reader's plan can open.
            Stream.concat(view.filings().stream(), view.deal().steps().stream().map(Deal.Step::event))
                    .filter(event -> byId.containsKey(event.id())).reduce((one, two) -> two)
                    .ifPresent(link -> (view.deal().status().ended() ? ended : open).add(row(view, link, tier)));
        }
        Comparator<Map<String, Object>> latestFirst = Comparator.comparing(row -> String.valueOf(row.get("updatedAt")));
        open.sort(latestFirst.reversed());
        ended.sort(latestFirst.reversed());
        Map<String, Object> output = new LinkedHashMap<>();
        output.put("items", open);
        output.put("ended", ended);
        output.put("priceSource", prices.source());
        return output;
    }

    private Instant newest(PlanTier tier) {
        return tier.delay().isZero() ? Instant.MAX : clock.instant().minus(tier.delay());
    }

    private Map<String, Object> row(TermService.DealView view, EventSignal link, PlanTier tier) {
        EventSignal target = view.deal().latest().event();
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("dealId", view.deal().id());
        row.put("eventId", link.id());
        row.put("market", target.market().code());
        row.put("marketLabel", target.market().label());
        row.put("ticker", target.ticker());
        row.put("companyName", target.companyName());
        row.put("filings", view.deal().steps().size() + view.filings().size());
        row.putAll(summary(view));
        row.put("deal", view.hold() == null ? metrics(view.terms(), tier) : null);
        return row;
    }

    private static Map<String, Object> summary(TermService.DealView view) {
        Deal deal = view.deal();
        Map<String, Object> output = new LinkedHashMap<>(status(view));
        output.put("hold", view.hold() == null || deal.status().ended() ? null : view.hold().message());
        output.put("announcedAt", deal.first().event().publishedAt().toString());
        output.put("updatedAt", deal.latest().event().publishedAt().toString());
        output.put("raises", deal.raises());
        output.put("extensions", deal.extensions());
        output.put("outcome", deal.end() == null ? null : outcome(view));
        return output;
    }

    private static Map<String, Object> status(TermService.DealView view) {
        DealStatus status = view.deal().status();
        return view.hold() == TermService.Hold.OVERDUE ? Map.of("status", "OVERDUE", "statusLabel", "待确认结果")
                : Map.of("status", status.name(), "statusLabel", status.label());
    }

    private static Map<String, Object> outcome(TermService.DealView view) {
        Deal deal = view.deal();
        Map<String, Object> progress = deal.end().progress();
        LocalDate start = LocalDate.ofInstant(deal.first().event().publishedAt(), deal.first().event().market().zone());
        LocalDate date = LocalDate.parse(String.valueOf(progress.get("effectiveDate")));
        Map<String, Object> output = new LinkedHashMap<>();
        output.put("date", date.toString());
        output.put("days", ChronoUnit.DAYS.between(start, date));
        output.put("reasonLabel", progress.get("reason") == null ? null
                : DealEndReason.valueOf(String.valueOf(progress.get("reason"))).label());
        // What the holders received, or what the failed deal had offered.
        output.put("cash", view.terms().number(TermField.CASH_PER_SHARE));
        output.put("exchangeRatio", view.terms().number(TermField.EXCHANGE_RATIO));
        return output;
    }

    /** The whole course of the deal that a filing belongs to, or null. Changes follow the same delay as the terms. */
    public Map<String, Object> progress(EventSignal event, List<EventSignal> visible, PlanTier tier) {
        Set<String> open = visible.stream().map(EventSignal::id).collect(Collectors.toSet());
        for (TermService.DealView view : terms.deals(newest(tier))) {
            boolean member = Stream.concat(view.deal().steps().stream().map(Deal.Step::event), view.filings().stream())
                    .anyMatch(item -> item.id().equals(event.id()));
            if (member) {
                Map<String, Object> output = new LinkedHashMap<>(summary(view));
                output.put("dealId", view.deal().id());
                List<Map<String, Object>> content = view.deal().steps().stream().flatMap(step -> content(step)).toList();
                output.put("locked", content.stream().anyMatch(item -> !open(item, tier)));
                output.put("opensAt", opensAt(content, tier));
                output.put("steps", view.deal().steps().stream().map(step -> step(step, open, tier)).toList());
                output.put("filings", view.filings().stream().filter(item -> open.contains(item.id()))
                        .sorted(Comparator.comparing(EventSignal::publishedAt).reversed())
                        .map(DealService::link).toList());
                return output;
            }
        }
        return null;
    }

    private static Map<String, Object> link(EventSignal event) {
        Map<String, Object> output = new LinkedHashMap<>();
        output.put("eventId", event.id());
        output.put("title", event.title());
        output.put("label", event.classification().label());
        output.put("publishedAt", event.publishedAt().toString());
        output.put("sourceUrl", event.raw().sourceUrl());
        return output;
    }

    /** The reviewed values and the quote behind a step. */
    private static Stream<Map<String, Object>> content(Deal.Step step) {
        return Stream.concat(step.changes().stream().map(change -> basis(change, step)),
                step.progress().get("quote") == null ? Stream.empty() : Stream.of(step.progress()));
    }

    /** A dropped term has no value of its own; its quote belongs to the status. */
    private static Map<String, Object> basis(Deal.Change change, Deal.Step step) {
        if (change.source() != null) {
            return change.source();
        }
        Map<String, Object> output = new LinkedHashMap<>();
        output.put("field", change.field().name());
        output.put("approvedAt", step.progress().get("approvedAt"));
        return output;
    }

    private Map<String, Object> step(Deal.Step step, Set<String> open, PlanTier tier) {
        Map<String, Object> output = link(step.event());
        if (!open.contains(step.event().id())) {
            output.put("eventId", null);
        }
        output.put("firstSeenAt", step.event().firstSeenAt().toString());
        output.put("firstSeenBasis", step.event().firstSeenBasis());
        output.put("reviewedAt", step.record().get("reviewedAt"));
        output.put("labels", step.labels());
        Map<String, Object> progress = step.progress();
        output.put("source", progress.get("quote") == null || !open(progress, tier) ? null : source(progress));
        output.put("changes", step.changes().stream().filter(change -> open(basis(change, step), tier)).map(change -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("field", change.field().name());
            item.put("label", change.field().label());
            item.put("type", change.field().type());
            item.put("from", change.from());
            item.put("to", change.to());
            item.put("source", change.source() == null ? null : source(change.source()));
            return item;
        }).toList());
        return output;
    }

    /** What reviewers have published about running deals after their first filing, for alerts. */
    public synchronized List<DealChange> changes() {
        long decisions = terms.decisionCount();
        if (changes == null || changes.decisions() != decisions) {
            changes = new Changes(decisions, terms.deals(Instant.MAX).stream()
                    .flatMap(view -> view.deal().steps().stream().skip(1)).map(DealService::change)
                    .flatMap(Optional::stream).toList());
        }
        return changes.items();
    }

    private static Optional<DealChange> change(Deal.Step step) {
        Map<String, Object> progress = step.progress();
        List<String> key = new ArrayList<>(List.of(step.event().id()));
        List<String> details = new ArrayList<>();
        for (Deal.Change change : step.changes()) {
            key.add(change.field().name() + "=" + change.to());
            details.add(change.field().label() + "：" + text(change.from()) + " → " + text(change.to())
                    + (change.source() == null ? "" : "\n  原文：“" + change.source().get("quote") + "”"));
        }
        if (step.statusChanged()) {
            String date = progress.get("effectiveDate") == null ? "" : "，日期 " + progress.get("effectiveDate");
            String reason = progress.get("reason") == null ? ""
                    : "，原因：" + DealEndReason.valueOf(String.valueOf(progress.get("reason"))).label();
            details.add("状态：" + step.status().label() + date + reason);
        }
        if (progress.get("quote") != null) {
            details.add("状态原文：“" + progress.get("quote") + "”");
        }
        key.addAll(List.of(step.status().name(), String.valueOf(progress.get("effectiveDate")),
                String.valueOf(progress.get("reason")), String.valueOf(progress.get("competing"))));
        if (step.changes().isEmpty() && !step.statusChanged() && !Json.bool(progress.get("competing"), false)) {
            return Optional.empty();
        }
        Instant at = content(step).map(item -> Json.instant(item.get("approvedAt"))).max(Comparator.naturalOrder()).orElseThrow();
        return Optional.of(new DealChange(step.event(), Hashes.sha256(String.join("|", key)).substring(0, 16), at, step.labels(),
                details, corrected(step.record())));
    }

    private static boolean corrected(Map<String, Object> record) {
        return Json.maps(record.get("revisions")).stream().filter(old -> "approved".equals(old.get("status")))
                .anyMatch(old -> !published(old).equals(published(record)));
    }

    private static List<String> published(Map<String, Object> record) {
        Map<String, Object> progress = Json.map(record.get("progress"));
        return Stream.concat(Json.maps(record.get("fields")).stream().map(item -> item.get("field") + "=" + item.get("value")).sorted(),
                Stream.of("status", "effectiveDate", "reason", "competing", "removed").map(name -> name + "=" + progress.get(name))).toList();
    }

    private static String text(Object value) {
        return value == null ? "无" : value instanceof Number number
                ? new BigDecimal(String.valueOf(number)).stripTrailingZeros().toPlainString() : String.valueOf(value);
    }

    /** Dates ahead in open deals. Terms that are being checked again are left out and counted. */
    public Map<String, Object> deadlines(List<EventSignal> visible, PlanTier tier, Predicate<EventSignal> watched) {
        Set<String> open = visible.stream().map(EventSignal::id).collect(Collectors.toSet());
        List<Map<String, Object>> items = new ArrayList<>();
        int onHold = 0;
        for (TermService.DealView view : terms.deals(newest(tier))) {
            EventSignal link = view.deal().steps().stream().map(Deal.Step::event).filter(event -> open.contains(event.id()))
                    .reduce((one, two) -> two).orElse(null);
            if (link == null || view.deal().status().ended()) {
                continue;
            }
            if (view.hold() != null && !view.hold().termsReadable()) {
                onHold++;
                continue;
            }
            for (TermField field : List.of(TermField.TENDER_EXPIRY, TermField.EXPECTED_CLOSE, TermField.OUTSIDE_DATE)) {
                Map<String, Object> term = view.deal().terms().get(field);
                // The expected end of a deal is free at once, the outside date opens with the other terms.
                if (term == null || field == TermField.OUTSIDE_DATE && !open(term, tier)) {
                    continue;
                }
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("date", term.get("value"));
                item.put("field", field.name());
                item.put("label", field.label());
                item.put("dealId", view.deal().id());
                item.put("eventId", link.id());
                item.put("market", link.market().code());
                item.put("ticker", link.ticker());
                item.put("companyName", link.companyName());
                item.put("watched", watched.test(link));
                item.putAll(status(view));
                items.add(item);
            }
        }
        items.sort(Comparator.comparing(item -> String.valueOf(item.get("date"))));
        return Map.of("items", items, "onHold", onHold);
    }

    private static Map<String, Object> source(Map<String, Object> item) {
        Map<String, Object> output = new LinkedHashMap<>();
        for (String name : List.of("quote", "document", "url", "offset")) {
            output.put(name, item.get(name));
        }
        return output;
    }

    private static LocalDate endDate(TermService.Published published) {
        String text = published.text(TermField.TENDER_EXPIRY) == null
                ? published.text(TermField.EXPECTED_CLOSE) : published.text(TermField.TENDER_EXPIRY);
        return text == null ? null : LocalDate.parse(text);
    }

    private Map<String, Object> metrics(TermService.Published published, PlanTier tier) {
        Market market = published.event().market();
        List<String> missing = new ArrayList<>();
        PriceStore.Bar target = freshPrice(market, published.event().ticker(), "目标公司行情", missing);

        Double cash = published.number(TermField.CASH_PER_SHARE);
        Double ratio = published.number(TermField.EXCHANGE_RATIO);
        Double stock = 0.0;
        if (ratio != null) {
            String acquirer = published.text(TermField.ACQUIRER_TICKER);
            PriceStore.Bar bar = null;
            if (acquirer == null) {
                missing.add("收购方代码");
            } else {
                bar = freshPrice(market, acquirer, "收购方行情", missing);
            }
            stock = bar == null ? null : ratio * bar.close();
        }
        Double offer = stock == null ? null : Objects.requireNonNullElse(cash, 0.0) + stock;
        Double breakPrice = published.number(TermField.UNAFFECTED_PRICE);
        if (breakPrice == null && tier.paid()) {
            missing.add("公告前股价");
        }
        LocalDate end = endDate(published);
        Long days = end == null ? null : ChronoUnit.DAYS.between(LocalDate.now(clock.withZone(market.zone())), end);
        if (end == null) {
            missing.add("预计完成日");
        }

        DealMetrics result = DealMetrics.of(target == null ? null : target.close(), offer, breakPrice, days);
        Map<String, Object> output = new LinkedHashMap<>();
        output.put("gross", result.gross());
        output.put("missing", missing);
        output.put("priceSource", prices.source());
        output.put("priceDate", target == null ? null : target.date().toString());
        output.put("locked", !tier.paid());
        // The price follows from the spread and the offer, so it is not worth hiding.
        output.put("price", target == null ? null : target.close());
        output.put("offer", offer);
        output.put("cash", cash);
        output.put("exchangeRatio", ratio);
        output.put("endDate", end == null ? null : end.toString());
        output.put("days", days);
        output.put("annualized", result.annualized());
        if (tier.paid()) {
            output.put("breakPrice", breakPrice);
            output.put("breakEven", result.breakEven());
        }
        return output;
    }

    private PriceStore.Bar freshPrice(Market market, String ticker, String label, List<String> missing) {
        PriceStore.Bar bar = prices.latest(market, ticker).orElse(null);
        if (bar == null) {
            missing.add(label);
            return null;
        }
        if (bar.date().isBefore(LocalDate.now(clock).minusDays(MAX_PRICE_AGE_DAYS))) {
            missing.add(label + "（最近一笔是 " + bar.date() + "，已过期）");
            return null;
        }
        return bar;
    }
}
