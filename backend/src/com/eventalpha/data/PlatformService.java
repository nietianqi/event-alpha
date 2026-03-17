package com.eventalpha.data;

import com.eventalpha.model.CalendarItem;
import com.eventalpha.model.EventCategory;
import com.eventalpha.model.EventSignal;
import com.eventalpha.model.Market;
import com.eventalpha.model.StrategyTemplate;
import com.eventalpha.model.WatchlistItem;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

public class PlatformService {
    private final List<EventSignal> events;
    private final List<CalendarItem> calendarItems;
    private final List<WatchlistItem> watchlistItems;
    private final List<StrategyTemplate> strategyTemplates;

    public PlatformService() {
        this.events = new ArrayList<>(SeedData.eventSignals());
        this.calendarItems = new ArrayList<>(SeedData.calendarItems());
        this.watchlistItems = new ArrayList<>(SeedData.watchlistItems());
        this.strategyTemplates = new ArrayList<>(SeedData.strategyTemplates());
    }

    public Map<String, Object> getDashboard() {
        List<EventSignal> sortedEvents = events.stream()
                .sorted(Comparator.comparingInt((EventSignal event) -> event.scoreBreakdown().total()).reversed())
                .toList();

        int totalEvents = events.size();
        int highPriority = (int) events.stream().filter(event -> event.scoreBreakdown().total() >= 72).count();
        int tradableWindow = (int) events.stream().filter(event -> event.scoreBreakdown().total() >= 80).count();
        int watchlistHits = (int) events.stream()
                .filter(event -> watchlistItems.stream().anyMatch(item -> item.ticker().equalsIgnoreCase(event.ticker())))
                .count();

        Map<EventCategory, Long> categoryCounts = events.stream()
                .collect(Collectors.groupingBy(EventSignal::category, LinkedHashMap::new, Collectors.counting()));

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("platform", Map.of(
                "name", "Event Alpha",
                "tagline", "跨中美日港的事件驱动研究与预警平台",
                "positioning", "先做研究工具、事件雷达与提醒，不做个性化荐股。",
                "complianceNote", "MVP 仅提供公开披露聚合、事件分类、评分与历史统计，不构成投资建议。"
        ));
        payload.put("heroMetrics", List.of(
                metric("今日新增事件", totalEvents, "四市场统一标准化"),
                metric("高优先级事件", highPriority, "A/B 级机会池"),
                metric("可交易窗口", tradableWindow, "适合继续跟踪"),
                metric("命中自选股", watchlistHits, "与提醒规则联动")
        ));
        payload.put("marketCards", List.of(
                marketCard(Market.US, "8-K / 13D / Form 4"),
                marketCard(Market.JP, "TDnet / 回购 / 股东还元"),
                marketCard(Market.CN, "可转债 / 重组 / 异动"),
                marketCard(Market.HK, "私有化 / 盈警 / 配售")
        ));
        payload.put("categoryBreakdown", categoryCounts.entrySet().stream()
                .map(entry -> Map.of(
                        "code", entry.getKey().code(),
                        "label", entry.getKey().label(),
                        "count", entry.getValue()
                ))
                .sorted(Comparator.comparingLong(entry -> -((Number) entry.get("count")).longValue()))
                .toList());
        payload.put("topSignals", sortedEvents.stream().limit(4).map(EventSignal::toMap).toList());
        payload.put("modules", List.of(
                Map.of("title", "事件雷达", "description", "抓官方披露、公司公告、交易所公告与日历型事件。"),
                Map.of("title", "评分引擎", "description", "给出方向、胜率、时效性、风险点与适合玩法。"),
                Map.of("title", "研究工作台", "description", "支持自选股、提醒、复盘、模板化研究。")
        ));
        payload.put("plans", List.of(
                plan("Free", "延迟事件流", "基础事件列表、有限提醒、少量历史样本"),
                plan("Pro", "实时提醒", "实时事件、评分、筛选、历史复盘、邮件/Telegram 通知"),
                plan("Desk", "团队与 API", "多席位、Webhook、CSV/JSON 导出、白标与协作")
        ));
        return payload;
    }

    public Map<String, Object> getEvents(Map<String, String> filters) {
        String marketFilter = normalize(filters.get("market"));
        String categoryFilter = normalize(filters.get("category"));
        String ratingFilter = normalize(filters.get("rating"));
        String query = normalize(filters.get("query"));
        String sortBy = normalize(filters.get("sortBy"));
        String sortDir = normalize(filters.get("sortDir"));
        int limit = parseBoundedInt(filters.get("limit"), 20, 1, 100, "limit");
        int offset = parseBoundedInt(filters.get("offset"), 0, 0, Integer.MAX_VALUE, "offset");

        Comparator<EventSignal> comparator = buildEventComparator(sortBy, sortDir);
        List<EventSignal> filteredEvents = events.stream()
                .filter(event -> marketFilter == null || "ALL".equalsIgnoreCase(marketFilter) || event.market().code().equalsIgnoreCase(marketFilter))
                .filter(event -> categoryFilter == null || "ALL".equalsIgnoreCase(categoryFilter) || event.category().code().equalsIgnoreCase(categoryFilter))
                .filter(event -> ratingFilter == null || "ALL".equalsIgnoreCase(ratingFilter) || event.scoreBreakdown().rating().code().equalsIgnoreCase(ratingFilter))
                .filter(event -> query == null || containsIgnoreCase(event.companyName(), query)
                        || containsIgnoreCase(event.ticker(), query)
                        || containsIgnoreCase(event.eventType(), query)
                        || containsIgnoreCase(event.summary(), query))
                .sorted(comparator)
                .toList();

        int total = filteredEvents.size();
        int fromIndex = Math.min(offset, total);
        int toIndex = Math.min(fromIndex + limit, total);
        List<Map<String, Object>> items = filteredEvents.subList(fromIndex, toIndex).stream()
                .map(EventSignal::toMap)
                .toList();

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("items", items);
        payload.put("total", total);
        payload.put("paging", Map.of(
                "limit", limit,
                "offset", offset,
                "returned", items.size(),
                "hasNext", toIndex < total
        ));
        payload.put("sort", Map.of(
                "sortBy", resolveSortBy(sortBy),
                "sortDir", resolveSortDir(sortDir)
        ));
        payload.put("facets", Map.of(
                "markets", List.of(
                        option("ALL", "全部市场"),
                        option("US", "美国"),
                        option("JP", "日本"),
                        option("CN", "中国"),
                        option("HK", "香港")
                ),
                "categories", List.of(
                        option("ALL", "全部类型"),
                        option(EventCategory.M_AND_A.code(), EventCategory.M_AND_A.label()),
                        option(EventCategory.BUYBACK.code(), EventCategory.BUYBACK.label()),
                        option(EventCategory.EARNINGS.code(), EventCategory.EARNINGS.label()),
                        option(EventCategory.DIVIDEND.code(), EventCategory.DIVIDEND.label()),
                        option(EventCategory.FUNDRAISING.code(), EventCategory.FUNDRAISING.label()),
                        option(EventCategory.SHAREHOLDER.code(), EventCategory.SHAREHOLDER.label()),
                        option(EventCategory.SUSPENSION.code(), EventCategory.SUSPENSION.label()),
                        option(EventCategory.REGULATORY.code(), EventCategory.REGULATORY.label()),
                        option(EventCategory.POLICY.code(), EventCategory.POLICY.label())
                ),
                "ratings", List.of(
                        option("ALL", "全部等级"),
                        option("A", "A 级"),
                        option("B", "B 级"),
                        option("C", "C 级"),
                        option("D", "D 级")
                )
        ));
        return payload;
    }

    public Optional<Map<String, Object>> getEventDetail(String eventId) {
        return events.stream()
                .filter(event -> event.id().equalsIgnoreCase(eventId))
                .findFirst()
                .map(EventSignal::toMap);
    }

    public Map<String, Object> getCalendar() {
        return Map.of(
                "title", "关键事件日历",
                "today", LocalDate.parse("2026-03-17").toString(),
                "items", calendarItems.stream().map(CalendarItem::toMap).toList()
        );
    }

    public Map<String, Object> getWatchlist() {
        return Map.of(
                "title", "研究工作台 / 自选股",
                "items", watchlistItems.stream().map(WatchlistItem::toMap).toList()
        );
    }

    public Map<String, Object> getBrief() {
        return Map.of(
                "title", "每日事件简报",
                "date", "2026-03-17",
                "sections", List.of(
                        Map.of(
                                "title", "今日主线",
                                "bullets", List.of(
                                        "日本回购与股东回报主题继续是最容易标准化评分的高质量样本。",
                                        "美股盘前指引上修类 8-K 仍是速度价值最高的入口。",
                                        "中国可转债强赎更适合规则提醒，不适合简单喊单。"
                                )
                        ),
                        Map.of(
                                "title", "高优先级提醒",
                                "bullets", List.of(
                                        "NQST 电话会需要确认订单提前确认是否具备可持续性。",
                                        "JadeLink 私有化需跟踪融资安排与法院会议门槛。",
                                        "云维新材异动公告后更偏向风险降温而非继续追涨。"
                                )
                        )
                )
        );
    }

    public Map<String, Object> getAlerts() {
        return Map.of(
                "channels", List.of(
                        Map.of("name", "Email", "description", "适合每日摘要和盘前提醒"),
                        Map.of("name", "Telegram", "description", "适合实时事件推送"),
                        Map.of("name", "企业微信", "description", "适合团队值班与合规留痕"),
                        Map.of("name", "Discord", "description", "适合交易社区协作"),
                        Map.of("name", "Browser Push", "description", "适合网页端即刻提醒")
                ),
                "rules", List.of(
                        "按市场提醒：US / JP / CN / HK",
                        "按事件类型提醒：回购、并购、财报、可转债等",
                        "按评分阈值提醒：例如总分 >= 80",
                        "按股票或关键词提醒：如 PBR、special dividend、13D"
                )
        );
    }

    public Map<String, Object> getTemplates() {
        return Map.of(
                "title", "策略模板库",
                "items", strategyTemplates.stream().map(StrategyTemplate::toMap).toList()
        );
    }

    private Map<String, Object> marketCard(Market market, String focus) {
        List<EventSignal> marketEvents = events.stream()
                .filter(event -> event.market() == market)
                .toList();
        int averageScore = (int) Math.round(marketEvents.stream()
                .mapToInt(event -> event.scoreBreakdown().total())
                .average()
                .orElse(0));
        int highPriority = (int) marketEvents.stream().filter(event -> event.scoreBreakdown().total() >= 72).count();
        int tradable = (int) marketEvents.stream().filter(event -> event.scoreBreakdown().total() >= 80).count();
        return Map.of(
                "market", market.code(),
                "label", market.label(),
                "focus", focus,
                "todayEvents", marketEvents.size(),
                "highPriority", highPriority,
                "tradableWindow", tradable,
                "averageScore", averageScore
        );
    }

    private Map<String, Object> metric(String label, int value, String note) {
        return Map.of("label", label, "value", value, "note", note);
    }

    private Map<String, Object> plan(String tier, String title, String description) {
        return Map.of("tier", tier, "title", title, "description", description);
    }

    private Map<String, Object> option(String code, String label) {
        return Map.of("code", code, "label", label);
    }

    private boolean containsIgnoreCase(String source, String query) {
        return source.toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT));
    }

    private String normalize(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private Comparator<EventSignal> buildEventComparator(String sortBy, String sortDir) {
        Comparator<EventSignal> comparator;
        String resolvedSortBy = resolveSortBy(sortBy);
        String resolvedSortDir = resolveSortDir(sortDir);

        if ("time".equalsIgnoreCase(resolvedSortBy)) {
            comparator = Comparator.comparing(EventSignal::publishedAt);
        } else {
            comparator = Comparator.comparingInt((EventSignal event) -> event.scoreBreakdown().total())
                    .thenComparing(EventSignal::publishedAt);
        }

        if ("desc".equalsIgnoreCase(resolvedSortDir)) {
            comparator = comparator.reversed();
        }
        return comparator;
    }

    private int parseBoundedInt(String raw, int fallback, int min, int max, String field) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        int parsed;
        try {
            parsed = Integer.parseInt(raw.trim());
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(field + " must be an integer");
        }
        if (parsed < min || parsed > max) {
            throw new IllegalArgumentException(field + " must be between " + min + " and " + max);
        }
        return parsed;
    }

    private String resolveSortBy(String sortBy) {
        if (sortBy == null) {
            return "score";
        }
        if ("score".equalsIgnoreCase(sortBy) || "time".equalsIgnoreCase(sortBy)) {
            return sortBy.toLowerCase(Locale.ROOT);
        }
        throw new IllegalArgumentException("sortBy must be score or time");
    }

    private String resolveSortDir(String sortDir) {
        if (sortDir == null) {
            return "desc";
        }
        if ("asc".equalsIgnoreCase(sortDir) || "desc".equalsIgnoreCase(sortDir)) {
            return sortDir.toLowerCase(Locale.ROOT);
        }
        throw new IllegalArgumentException("sortDir must be asc or desc");
    }
}
