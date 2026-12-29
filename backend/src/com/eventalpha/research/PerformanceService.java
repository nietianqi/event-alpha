package com.eventalpha.research;

import com.eventalpha.billing.PlanTier;
import com.eventalpha.config.AppConfig;
import com.eventalpha.model.EventCategory;
import com.eventalpha.model.EventSignal;
import com.eventalpha.model.Market;
import com.eventalpha.prices.PriceStore;
import com.eventalpha.terms.TermKind;
import com.eventalpha.terms.TermService;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Historical excess returns after buyback and deal announcements, following section 5.2 of the business
 * document, in two views that must not be mixed up:
 *
 * <ul>
 * <li>"reaction" starts at the announcement. It describes the market, but nobody could have traded on this
 *     platform's signal at that price when the filing was captured or reviewed later.
 * <li>"signal" starts when the platform really had the signal: the first stored version that qualified, or
 *     the first approval for terms that need a review. Costs are deducted.
 * </ul>
 *
 * With daily prices the first tradable price after an intraday time is unknown, so entry is the next open.
 */
public final class PerformanceService {
    static final int[] HORIZONS = {1, 3, 10, 20};
    public static final int MIN_SAMPLE = 30;
    private static final double IN_SAMPLE_SHARE = 0.7;
    private static final int MAX_CASES = 50;
    /** Follow-up notices of the same programme would otherwise count one decision several times. */
    private static final int REPEAT_WINDOW_DAYS = 30;
    private static final Set<String> BUYBACK_DECISIONS = Set.of("决定回购股份", "要约方式回购", "回购方案", "发行人要约回购");

    private final TermService terms;
    private final PriceStore prices;
    private final Function<String, List<EventSignal>> versions;
    private final int costBps;
    /** Old versions never change, so the answer for one version of an event can be kept. */
    private final Map<String, Optional<Instant>> qualifiedAt = new ConcurrentHashMap<>();

    /** @param versions all stored versions of an event, oldest first */
    public PerformanceService(AppConfig config, TermService terms, PriceStore prices,
                              Function<String, List<EventSignal>> versions) {
        this.versions = versions;
        this.terms = terms;
        this.prices = prices;
        this.costBps = config.integer("EVENT_ALPHA_ROUND_TRIP_COST_BPS", 30, 0, 1000);
    }

    /** An event together with the moment from which its return is measured. */
    record Start(EventSignal event, Instant at) {
    }

    /** Excess returns by horizon; a horizon that has not been reached yet is null. */
    record Case(Start start, LocalDate entryDate, Double[] excess, boolean seriesEnded) {
    }

    public Map<String, Object> report(List<EventSignal> visible, PlanTier tier) {
        List<Map<String, Object>> groups = new ArrayList<>();
        for (TermKind kind : TermKind.values()) {
            List<Start> reactions = reactions(visible, kind);
            List<Start> signals = signals(visible, kind);
            for (Market market : Market.values()) {
                List<Start> announced = withoutRepeats(reactions, market);
                List<Start> available = withoutRepeats(signals.stream().filter(PerformanceService::capturedLive).toList(), market);
                if (announced.isEmpty() && available.isEmpty()) {
                    continue;
                }
                Map<String, Object> group = new LinkedHashMap<>();
                group.put("kind", kind.name());
                group.put("label", kind.label());
                group.put("market", market.code());
                group.put("marketLabel", market.label());
                group.put("signal", view(market, available, costBps, tier));
                group.put("reaction", view(market, announced, 0, tier));
                group.put("importedEvents", signals.stream()
                        .filter(start -> start.event().market() == market && !capturedLive(start)).count());
                groups.add(group);
            }
        }
        Map<String, Object> output = new LinkedHashMap<>();
        output.put("groups", groups);
        output.put("priceSource", prices.source());
        output.put("costBps", costBps);
        output.put("minSample", MIN_SAMPLE);
        output.put("horizons", HORIZONS_LIST);
        output.put("locked", !tier.paid());
        return output;
    }

    private static final List<Integer> HORIZONS_LIST = Arrays.stream(HORIZONS).boxed().toList();

    /** Deals count only after review, because a title does not say whether the filer is buyer or target. */
    private List<Start> reactions(List<EventSignal> visible, TermKind kind) {
        Stream<EventSignal> reviewed = terms.published(visible, kind).stream().map(TermService.Published::event);
        Stream<EventSignal> classified = visible.stream().filter(event -> qualifies(event, kind));
        return Stream.concat(reviewed, classified).distinct().map(event -> new Start(event, event.publishedAt())).toList();
    }

    /** Includes events that were reclassified or withdrawn later: at the time, readers did get the signal. */
    private List<Start> signals(List<EventSignal> visible, TermKind kind) {
        Map<String, Instant> approvals = terms.firstApprovals(kind);
        List<Start> output = new ArrayList<>();
        for (EventSignal event : visible) {
            Stream.of(Optional.ofNullable(approvals.get(event.id())), firstQualified(event, kind))
                    .flatMap(Optional::stream).min(Comparator.naturalOrder())
                    .ifPresent(at -> output.add(new Start(event, at)));
        }
        return output;
    }

    private static boolean qualifies(EventSignal event, TermKind kind) {
        return kind == TermKind.BUYBACK && event.category() == EventCategory.BUYBACK && !event.classification().correction()
                && BUYBACK_DECISIONS.contains(event.classification().label());
    }

    private Optional<Instant> firstQualified(EventSignal event, TermKind kind) {
        if (kind != TermKind.BUYBACK) {
            return Optional.empty();
        }
        if (event.version() == 1) {
            return qualifies(event, kind) ? Optional.of(event.recordedAt()) : Optional.empty();
        }
        return qualifiedAt.computeIfAbsent(event.id() + ":" + event.version(), key -> versions.apply(event.id()).stream()
                .filter(version -> qualifies(version, kind)).map(EventSignal::recordedAt).min(Comparator.naturalOrder()));
    }

    /** Events imported from an old snapshot have no known capture time, so they cannot test the signal. */
    private static boolean capturedLive(Start start) {
        return EventSignal.BASIS_LIVE.equals(start.event().firstSeenBasis());
    }

    private static List<Start> withoutRepeats(List<Start> starts, Market market) {
        Map<String, Start> last = new HashMap<>();
        List<Start> output = new ArrayList<>();
        starts.stream().filter(start -> start.event().market() == market).sorted(Comparator.comparing(Start::at)).forEach(start -> {
            Start previous = last.get(start.event().ticker());
            if (previous == null || previous.at().plusSeconds(REPEAT_WINDOW_DAYS * 86_400L).isBefore(start.at())) {
                output.add(start);
                last.put(start.event().ticker(), start);
            }
        });
        return output;
    }

    private Map<String, Object> view(Market market, List<Start> starts, int cost, PlanTier tier) {
        List<PriceStore.Bar> index = prices.bars(market, PriceStore.INDEX);
        List<Case> cases = new ArrayList<>();
        int missingPrices = 0;
        for (Start start : starts) {
            Case item = evaluate(start, index, prices.bars(market, start.event().ticker()), cost);
            if (item == null) {
                missingPrices++;
            } else {
                cases.add(item);
            }
        }
        cases.sort(Comparator.comparing(Case::entryDate));
        int split = (int) Math.round(cases.size() * IN_SAMPLE_SHARE);

        Map<String, Object> output = new LinkedHashMap<>();
        output.put("events", starts.size());
        output.put("sample", cases.size());
        output.put("missingPrices", missingPrices);
        if (tier.paid()) {
            output.put("seriesEnded", cases.stream().filter(Case::seriesEnded).count());
            output.put("all", statistics(cases));
            output.put("inSample", statistics(cases.subList(0, split)));
            output.put("outOfSample", statistics(cases.subList(split, cases.size())));
            output.put("cases", cases.stream().sorted(Comparator.comparing(Case::entryDate).reversed()).limit(MAX_CASES)
                    .map(PerformanceService::toMap).toList());
        }
        return output;
    }

    private static Map<String, Object> toMap(Case item) {
        Map<String, Object> row = new LinkedHashMap<>();
        EventSignal event = item.start().event();
        row.put("eventId", event.id());
        row.put("ticker", event.ticker());
        row.put("companyName", event.companyName());
        row.put("publishedAt", event.publishedAt().toString());
        row.put("startAt", item.start().at().toString());
        row.put("entryDate", item.entryDate().toString());
        row.put("excess", Arrays.asList(item.excess()));
        row.put("seriesEnded", item.seriesEnded());
        return row;
    }

    /**
     * Buys at the entry day's open and sells at the close of the n-th session, minus the index over the same
     * time and minus costs. The index defines the sessions. A stock whose prices end earlier, for example
     * after a completed deal or a delisting, keeps its last close, so it is not dropped from the sample.
     */
    static Case evaluate(Start from, List<PriceStore.Bar> index, List<PriceStore.Bar> stock, int costBps) {
        LocalDate earliest = earliestEntry(from);
        PriceStore.Bar entry = stock.stream().filter(bar -> !bar.date().isBefore(earliest)).findFirst().orElse(null);
        if (entry == null) {
            return null;
        }
        int start = 0;
        while (start < index.size() && index.get(start).date().isBefore(entry.date())) {
            start++;
        }
        if (start == index.size() || !index.get(start).date().equals(entry.date())
                || index.get(0).date().isAfter(earliest)) {
            return null;
        }
        LocalDate lastStock = stock.get(stock.size() - 1).date();
        LocalDate lastIndex = index.get(index.size() - 1).date();
        boolean ended = false;
        Double[] excess = new Double[HORIZONS.length];
        for (int position = 0; position < HORIZONS.length; position++) {
            int exitIndex = start + HORIZONS[position] - 1;
            if (exitIndex >= index.size()) {
                continue;
            }
            PriceStore.Bar indexExit = index.get(exitIndex);
            PriceStore.Bar stockExit = entry;
            for (PriceStore.Bar bar : stock) {
                if (!bar.date().isBefore(entry.date()) && !bar.date().isAfter(indexExit.date())) {
                    stockExit = bar;
                }
            }
            ended |= lastStock.isBefore(indexExit.date()) && lastStock.isBefore(lastIndex);
            excess[position] = stockExit.close() / entry.open() - indexExit.close() / index.get(start).open() - costBps / 10_000.0;
        }
        return new Case(from, entry.date(), excess, ended);
    }

    private static LocalDate earliestEntry(Start from) {
        Market market = from.event().market();
        ZonedDateTime local = from.at().atZone(market.zone());
        LocalTime open = market == Market.JP ? LocalTime.of(9, 0) : LocalTime.of(9, 30);
        return local.toLocalTime().isBefore(open) ? local.toLocalDate() : local.toLocalDate().plusDays(1);
    }

    static List<Map<String, Object>> statistics(Collection<Case> cases) {
        List<Map<String, Object>> output = new ArrayList<>();
        for (int position = 0; position < HORIZONS.length; position++) {
            int index = position;
            double[] values = cases.stream().map(item -> item.excess()[index]).filter(value -> value != null)
                    .mapToDouble(Double::doubleValue).sorted().toArray();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("horizon", HORIZONS[position]);
            row.put("n", values.length);
            if (values.length >= MIN_SAMPLE) {
                long wins = Arrays.stream(values).filter(value -> value > 0).count();
                double[] interval = Proportion.wilson95(wins, values.length);
                row.put("median", quantile(values, 0.5));
                row.put("p25", quantile(values, 0.25));
                row.put("p75", quantile(values, 0.75));
                row.put("winRate", (double) wins / values.length);
                row.put("winRateLow", interval[0]);
                row.put("winRateHigh", interval[1]);
            }
            output.add(row);
        }
        return output;
    }

    static double quantile(double[] sorted, double probability) {
        double position = probability * (sorted.length - 1);
        int lower = (int) Math.floor(position);
        int upper = Math.min(lower + 1, sorted.length - 1);
        return sorted[lower] + (position - lower) * (sorted[upper] - sorted[lower]);
    }
}
