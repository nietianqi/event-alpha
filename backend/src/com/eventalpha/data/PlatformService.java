package com.eventalpha.data;

import com.eventalpha.billing.PlanTier;
import com.eventalpha.billing.SourceLicences;
import com.eventalpha.config.AppConfig;
import com.eventalpha.data.source.CninfoAnnouncementCollector;
import com.eventalpha.data.source.ExternalEventCollector;
import com.eventalpha.data.source.IngestionService;
import com.eventalpha.data.source.JpxTdnetCollector;
import com.eventalpha.data.source.LegacySnapshotImporter;
import com.eventalpha.data.source.SecEdgarAtomCollector;
import com.eventalpha.data.store.EventHistoryStore;
import com.eventalpha.model.EventCategory;
import com.eventalpha.model.EventSignal;
import com.eventalpha.model.Market;
import com.eventalpha.model.Rating;
import com.eventalpha.model.StrategyTemplate;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Read side of the product. Every query goes through {@link #visibleEvents}, which applies the plan's limits. */
public class PlatformService implements AutoCloseable {
    private static final Duration DAY = Duration.ofDays(1);
    private static final Comparator<EventSignal> BY_SCORE =
            Comparator.comparingInt((EventSignal event) -> event.scoreBreakdown().total())
                    .thenComparing(EventSignal::publishedAt);

    private final Clock clock;
    private final EventHistoryStore store;
    private final IngestionService ingestion;
    private final List<String> activeCollectors;
    private final List<Market> activeMarkets;

    public PlatformService(AppConfig config, Clock clock) {
        this.clock = clock;
        this.activeCollectors = config.list("EVENT_ALPHA_COLLECTORS", SourceLicences.DEFAULT_COLLECTORS);
        List<ExternalEventCollector> collectors = activeCollectors.stream()
                .map(name -> collector(name, config, clock))
                .toList();
        this.activeMarkets = Stream.of(Market.values())
                .filter(market -> activeCollectors.contains(collectorOf(market)))
                .toList();
        this.store = new EventHistoryStore(config.storageDir(), clock);
        try {
            LegacySnapshotImporter.importAll(store, LegacySnapshotImporter.snapshotFiles(config.storageDir()));
            store.reclassify();
        } catch (IOException | RuntimeException exception) {
            store.close();
            throw new IllegalStateException("Cannot prepare event history: " + exception.getMessage(), exception);
        }
        this.ingestion = new IngestionService(collectors, store, config);
    }

    private static ExternalEventCollector collector(String name, AppConfig config, Clock clock) {
        return switch (name) {
            case "sec" -> new SecEdgarAtomCollector(config, clock);
            case "jpx" -> new JpxTdnetCollector(config);
            case "cninfo" -> new CninfoAnnouncementCollector(config, clock);
            case "hkex" -> throw new IllegalStateException(
                    "HKEXnews 的条款禁止程序抓取，采集器已移除。取得数据授权后需要接入授权接口。");
            default -> throw new IllegalStateException("EVENT_ALPHA_COLLECTORS: unknown source " + name);
        };
    }

    private static String collectorOf(Market market) {
        return switch (market) {
            case US -> "sec";
            case JP -> "jpx";
            case CN -> "cninfo";
            case HK -> "hkex";
        };
    }

    public void start() {
        ingestion.start();
    }

    @Override
    public void close() {
        ingestion.stop();
        store.close();
    }

    /** Events the plan may see now: enabled sources, past the plan's delay, inside its history length. */
    public List<EventSignal> visibleEvents(PlanTier tier) {
        Instant now = clock.instant();
        Instant newest = tier.delay().isZero() ? Instant.MAX : now.minus(tier.delay());
        Instant oldest = now.atZone(ZoneOffset.UTC).minusMonths(tier.historyMonths()).toInstant();
        return store.latestEvents().stream()
                .filter(event -> activeCollectors.contains(event.raw().collector()))
                .filter(event -> !event.publishedAt().isAfter(newest) && !event.publishedAt().isBefore(oldest))
                .toList();
    }

    public static Map<String, Object> toCard(EventSignal event, PlanTier tier) {
        Map<String, Object> card = event.toMap();
        if (!tier.paid()) {
            Map<String, Object> score = new LinkedHashMap<>(Json.map(card.get("score")));
            score.keySet().removeAll(List.of("impact", "certainty", "urgency", "directionClarity"));
            score.put("locked", true);
            card.put("score", score);
        }
        return card;
    }

    public Map<String, Object> dashboard(PlanTier tier) {
        List<EventSignal> events = visibleEvents(tier);
        Instant dayAgo = clock.instant().minus(DAY);
        List<EventSignal> today = events.stream().filter(event -> event.publishedAt().isAfter(dayAgo)).toList();

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("generatedAt", clock.instant().toString());
        payload.put("tier", tier.code());
        payload.put("delayMinutes", tier.delay().toMinutes());
        payload.put("defaultAlertThreshold", Rating.DEFAULT_ALERT_THRESHOLD);
        payload.put("complianceNote", "公开披露信息的整理与检索，不构成投资建议。");
        // Shown only once they are computed from licensed prices and recorded outcomes.
        payload.put("features", Map.of("valuation", false, "trend", false, "performance", false));
        payload.put("stats", Map.of(
                "last24h", today.size(),
                "highPriority24h", countHighPriority(today),
                "manualReview24h", today.stream().filter(event -> event.classification().manualReview()).count(),
                "totalVisible", events.size()));
        payload.put("marketCards", activeMarkets.stream().map(market -> marketCard(market, events, dayAgo)).toList());
        payload.put("categoryBreakdown", categoryCounts(today));
        payload.put("facets", facets());
        return payload;
    }

    private static long countHighPriority(List<EventSignal> events) {
        return events.stream()
                .filter(event -> event.scoreBreakdown().total() >= Rating.DEFAULT_ALERT_THRESHOLD)
                .count();
    }

    private static Map<String, Object> marketCard(Market market, List<EventSignal> events, Instant dayAgo) {
        List<EventSignal> inMarket = events.stream().filter(event -> event.market() == market).toList();
        List<EventSignal> recent = inMarket.stream().filter(event -> event.publishedAt().isAfter(dayAgo)).toList();
        Map<String, Object> card = new LinkedHashMap<>();
        card.put("market", market.code());
        card.put("label", market.label());
        card.put("source", market.source());
        card.put("last24h", recent.size());
        card.put("highPriority24h", countHighPriority(recent));
        card.put("lastPublishedAt", inMarket.stream().map(EventSignal::publishedAt).max(Comparator.naturalOrder())
                .map(Instant::toString).orElse(null));
        return card;
    }

    private static List<Map<String, Object>> categoryCounts(List<EventSignal> events) {
        Map<EventCategory, Long> counts = events.stream()
                .collect(Collectors.groupingBy(EventSignal::category, Collectors.counting()));
        return counts.entrySet().stream()
                .sorted(Map.Entry.<EventCategory, Long>comparingByValue().reversed())
                .map(entry -> Map.<String, Object>of("code", entry.getKey().code(), "label", entry.getKey().label(),
                        "count", entry.getValue()))
                .toList();
    }

    private Map<String, Object> facets() {
        Function<String[], Map<String, Object>> option = pair -> Map.of("code", pair[0], "label", pair[1]);
        List<Map<String, Object>> markets = new ArrayList<>(List.of(option.apply(new String[]{"ALL", "全部市场"})));
        activeMarkets.forEach(market -> markets.add(option.apply(new String[]{market.code(), market.label()})));
        List<Map<String, Object>> categories = new ArrayList<>(List.of(option.apply(new String[]{"ALL", "全部类型"})));
        for (EventCategory category : EventCategory.values()) {
            categories.add(option.apply(new String[]{category.code(), category.label()}));
        }
        List<Map<String, Object>> ratings = new ArrayList<>(List.of(option.apply(new String[]{"ALL", "全部优先级"})));
        for (Rating rating : Rating.values()) {
            ratings.add(option.apply(new String[]{rating.code(), rating.code() + " " + rating.action()}));
        }
        return Map.of("markets", markets, "categories", categories, "ratings", ratings);
    }

    public Map<String, Object> events(Map<String, String> filters, PlanTier tier) {
        String market = filter(filters, "market");
        String category = filter(filters, "category");
        String rating = filter(filters, "rating");
        String query = filter(filters, "query");
        LocalDate dateFrom = date(filters, "dateFrom");
        LocalDate dateTo = date(filters, "dateTo");
        String sortBy = choice(filters, "sortBy", "time", List.of("time", "score", "opportunity"));
        String sortDir = choice(filters, "sortDir", "desc", List.of("desc", "asc"));
        int limit = bounded(filters, "limit", 20, 1, 100);
        int offset = bounded(filters, "offset", 0, 0, Integer.MAX_VALUE - 100);

        Comparator<EventSignal> order = "time".equals(sortBy)
                ? Comparator.comparing(EventSignal::publishedAt).thenComparing(EventSignal::id)
                : BY_SCORE.thenComparing(EventSignal::id);
        List<EventSignal> matches = visibleEvents(tier).stream()
                .filter(event -> market == null || event.market().code().equalsIgnoreCase(market))
                .filter(event -> category == null || event.category().code().equalsIgnoreCase(category))
                .filter(event -> rating == null || event.scoreBreakdown().rating().code().equalsIgnoreCase(rating))
                .filter(event -> query == null || matchesText(event, query))
                .filter(event -> dateFrom == null || !localDate(event).isBefore(dateFrom))
                .filter(event -> dateTo == null || !localDate(event).isAfter(dateTo))
                .sorted("desc".equals(sortDir) ? order.reversed() : order)
                .toList();
        int from = Math.min(offset, matches.size());
        int to = Math.min(from + limit, matches.size());

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("tier", tier.code());
        payload.put("delayMinutes", tier.delay().toMinutes());
        payload.put("items", matches.subList(from, to).stream().map(event -> toCard(event, tier)).toList());
        payload.put("total", matches.size());
        payload.put("paging", Map.of("limit", limit, "offset", offset, "returned", to - from, "hasNext", to < matches.size()));
        payload.put("sort", Map.of("sortBy", sortBy, "sortDir", sortDir));
        return payload;
    }

    /** Trading days are local to the market, so an event belongs to its market's calendar date. */
    private static LocalDate localDate(EventSignal event) {
        return event.publishedAt().atZone(event.market().zone()).toLocalDate();
    }

    public static boolean matchesText(EventSignal event, String query) {
        String needle = query.toLowerCase(Locale.ROOT);
        return Stream.of(event.ticker(), event.companyName(), event.title(), event.classification().label(),
                        event.raw().summary(), event.raw().relatedParty())
                .anyMatch(text -> text.toLowerCase(Locale.ROOT).contains(needle));
    }

    /** Every event from the enabled sources, for background work and reviewers only. */
    public List<EventSignal> allEvents() {
        return store.latestEvents().stream()
                .filter(event -> activeCollectors.contains(event.raw().collector())).toList();
    }

    public List<String> activeCollectors() {
        return activeCollectors;
    }

    /** Publication time of the oldest stored event, so that plans do not promise history that is not there yet. */
    public String historyStart() {
        return allEvents().stream().map(EventSignal::publishedAt).min(Comparator.naturalOrder())
                .map(Instant::toString).orElse(null);
    }

    public Optional<EventSignal> visibleEvent(String id, PlanTier tier) {
        return visibleEvents(tier).stream().filter(event -> event.id().equals(id)).findFirst();
    }

    /** All stored versions of one event, oldest first. */
    public List<EventSignal> history(String id) {
        try {
            return store.versions(id);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    public List<Map<String, Object>> versions(String id) throws IOException {
        return store.versions(id).stream().map(EventSignal::toMap).toList();
    }

    /** Counts for each day of a month plus that month's most significant events. */
    public Map<String, Object> calendar(String rawMonth, PlanTier tier) {
        YearMonth month;
        try {
            month = rawMonth == null || rawMonth.isBlank()
                    ? YearMonth.from(clock.instant().atZone(ZoneOffset.UTC)) : YearMonth.parse(rawMonth);
        } catch (DateTimeException exception) {
            throw new IllegalArgumentException("month must look like 2026-12");
        }
        TreeMap<LocalDate, List<EventSignal>> byDay = visibleEvents(tier).stream()
                .filter(event -> YearMonth.from(localDate(event)).equals(month))
                .collect(Collectors.groupingBy(PlatformService::localDate, TreeMap::new, Collectors.toList()));
        List<Map<String, Object>> days = byDay.entrySet().stream().map(entry -> {
            Map<String, Object> day = new LinkedHashMap<>();
            day.put("date", entry.getKey().toString());
            day.put("total", entry.getValue().size());
            day.put("highPriority", countHighPriority(entry.getValue()));
            day.put("items", entry.getValue().stream().sorted(BY_SCORE.reversed()).limit(12)
                    .map(event -> toCard(event, tier)).toList());
            return day;
        }).toList();
        return Map.of("month", month.toString(), "days", days, "dateBasis", "按公告发布日（各市场当地时间）");
    }

    public Map<String, Object> brief(PlanTier tier) {
        Instant now = clock.instant();
        List<EventSignal> recent = visibleEvents(tier).stream()
                .filter(event -> event.publishedAt().isAfter(now.minus(DAY)))
                .toList();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("from", now.minus(DAY).toString());
        payload.put("to", now.toString());
        payload.put("total", recent.size());
        payload.put("highPriority", countHighPriority(recent));
        payload.put("categories", categoryCounts(recent));
        payload.put("sections", activeMarkets.stream().map(market -> {
            List<EventSignal> inMarket = recent.stream().filter(event -> event.market() == market).toList();
            Map<String, Object> section = new LinkedHashMap<>();
            section.put("market", market.code());
            section.put("label", market.label());
            section.put("total", inMarket.size());
            section.put("items", inMarket.stream().sorted(BY_SCORE.reversed()).limit(5)
                    .map(event -> toCard(event, tier)).toList());
            return section;
        }).toList());
        return payload;
    }

    public Map<String, Object> templates() {
        return Map.of("items", List.of(
                new StrategyTemplate("tpl-buyback", "回购公告研究清单", "适用于日股与美股的回购事件，重点核对执行进度与注销安排。",
                        List.of(Market.JP, Market.US), "回购金额、比例和期限明确，并说明资金来源。",
                        "公告后长期不执行，或上限明显低于流通盘的常见水平。", "宣布回购不等于一定买满上限。"),
                new StrategyTemplate("tpl-mna", "并购与要约价差清单", "核心是判断完成概率与剩余价差，配合套利计算器使用。",
                        List.of(Market.US, Market.JP), "对价形式、资金来源、审批条件和预计完成日明确。",
                        "融资条件变化、反垄断阻碍，或重要股东反对。", "交易失败时的回撤通常大于剩余价差。"),
                new StrategyTemplate("tpl-cb", "可转债赎回规则清单", "适用于 A 股可转债赎回和转股价调整的条款核对。",
                        List.of(Market.CN), "赎回条款已触发，最后转股日和赎回价格明确。",
                        "公司公告不行使赎回权，或调整条款。", "错过最后转股日可能按赎回价结算。")
        ).stream().map(StrategyTemplate::toMap).toList());
    }

    public Map<String, Object> ingestionStatus() {
        Map<String, Object> payload = new LinkedHashMap<>(ingestion.status());
        payload.put("history", store.stats());
        payload.put("sourceCatalog", sourceCatalog());
        return payload;
    }

    public Map<String, Object> refreshIngestion() {
        ingestion.requestRefresh();
        return ingestionStatus();
    }

    public List<Map<String, Object>> sourceCatalog() {
        return List.of(
                source("US", "sec", "SEC EDGAR", "免费使用，需在请求中写明真实联系方式", "allowed",
                        List.of("8-K", "13D", "要约收购", "私有化", "并购委托书"), "https://www.sec.gov/edgar/search/"),
                source("JP", "jpx", "JPX TDnet", "仅限内部试用；收费前需改用官方 TDnet API", "licence_needed",
                        List.of("适时披露（英文）"), "https://www.jpx.co.jp/english/listing/disclosure/index.html"),
                source("CN", "cninfo", "巨潮资讯（深市）", "取得书面授权前不进入收费版", "licence_needed",
                        List.of("深市公告"), "https://www.cninfo.com.cn/"),
                source("HK", "hkex", "HKEXnews", "条款禁止程序抓取，已停用", "prohibited",
                        List.of(), "https://www.hkexnews.hk/")
        );
    }

    private Map<String, Object> source(String market, String collector, String name, String licence, String licenceStatus,
                                       List<String> coverage, String url) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("market", market);
        row.put("collector", collector);
        row.put("name", name);
        row.put("enabled", activeCollectors.contains(collector));
        row.put("licence", licence);
        row.put("licenceStatus", licenceStatus);
        row.put("coverage", coverage);
        row.put("url", url);
        return row;
    }

    private static String filter(Map<String, String> filters, String name) {
        String value = Json.text(filters.get(name));
        return value == null || "ALL".equalsIgnoreCase(value) ? null : value;
    }

    private static LocalDate date(Map<String, String> filters, String name) {
        String value = Json.text(filters.get(name));
        try {
            return value == null ? null : LocalDate.parse(value);
        } catch (DateTimeException exception) {
            throw new IllegalArgumentException(name + " must look like 2026-12-28");
        }
    }

    private static String choice(Map<String, String> filters, String name, String fallback, List<String> allowed) {
        String value = Json.text(filters.get(name), fallback).toLowerCase(Locale.ROOT);
        if (!allowed.contains(value)) {
            throw new IllegalArgumentException(name + " must be one of " + allowed);
        }
        return value;
    }

    private static int bounded(Map<String, String> filters, String name, int fallback, int min, int max) {
        String value = Json.text(filters.get(name));
        if (value == null) {
            return fallback;
        }
        int parsed = Json.integer(value, Integer.MIN_VALUE);
        if (parsed < min || parsed > max) {
            throw new IllegalArgumentException(name + " must be between " + min + " and " + max);
        }
        return parsed;
    }
}
