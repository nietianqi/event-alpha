package com.eventalpha.rules;

import com.eventalpha.api.ForbiddenException;
import com.eventalpha.billing.PlanTier;
import com.eventalpha.data.Json;
import com.eventalpha.data.PlatformService;
import com.eventalpha.data.store.JsonRecordStore;
import com.eventalpha.model.EventCategory;
import com.eventalpha.model.EventSignal;
import com.eventalpha.model.Market;
import com.eventalpha.model.Rating;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Alert rules, watchlist entries, and the in-site notifications they produce. Every method takes the id of
 * the signed-in user, so nobody can reach another user's records.
 */
public final class RuleService {
    /** Every match this recent is kept, however many there are, because it may still have to be mailed. */
    public static final Duration LOOKBACK = Duration.ofDays(7);
    private static final Duration NEW_RULE_LOOKBACK = Duration.ofDays(1);
    private static final int MAX_OLDER_TRIGGERS = 500;

    private final PlatformService platform;
    private final Supplier<List<DealChange>> dealChanges;
    private final Clock clock;
    /** kind is "alert" or "watchlist"; both kinds count towards the plan's limit. */
    private final JsonRecordStore rules;
    private final JsonRecordStore triggers;

    /** @param dealChanges reviewed changes of running deals; they alert paid users who watch the target */
    public RuleService(Path storageDir, PlatformService platform, Supplier<List<DealChange>> dealChanges, Clock clock) {
        this.dealChanges = dealChanges;
        this.platform = platform;
        this.clock = clock;
        this.rules = new JsonRecordStore(storageDir.resolve("rules.db.json"), "userId", "id");
        this.triggers = new JsonRecordStore(storageDir.resolve("triggers.db.json"), "userId", "id");
    }

    public Map<String, Object> list(String userId, PlanTier tier, String kind) {
        List<Map<String, Object>> all = ordered(userId);
        Set<Object> active = activeIds(all, tier);
        List<Map<String, Object>> items = all.stream()
                .filter(rule -> kind.equals(rule.get("kind")))
                .peek(rule -> rule.put("overLimit", !active.contains(rule.get("id"))))
                .toList();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("items", items);
        payload.put("used", all.size());
        payload.put("limit", tier.maxRules());
        return payload;
    }

    public Map<String, Object> watchlist(String userId, PlanTier tier) {
        Map<String, Object> payload = list(userId, tier, "watchlist");
        List<EventSignal> events = platform.visibleEvents(tier);
        for (Map<String, Object> item : Json.maps(payload.get("items"))) {
            List<EventSignal> own = events.stream().filter(event -> sameSecurity(item, event)).toList();
            item.put("eventCount", own.size());
            item.put("latestEvent", own.stream().max(Comparator.comparing(EventSignal::publishedAt))
                    .map(event -> PlatformService.toCard(event, tier)).orElse(null));
        }
        return payload;
    }

    private List<Map<String, Object>> ordered(String userId) {
        return rules.listByUser(userId).stream()
                .sorted(Comparator.comparing((Map<String, Object> rule) -> String.valueOf(rule.get("createdAt"))))
                .collect(Collectors.toCollection(ArrayList::new));
    }

    /** After a downgrade the oldest rules keep working; the rest are kept but paused. */
    private static Set<Object> activeIds(List<Map<String, Object>> ordered, PlanTier tier) {
        return ordered.stream().limit(tier.maxRules()).map(rule -> rule.get("id"))
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    public synchronized void saveAlert(String userId, PlanTier tier, Map<String, Object> input) {
        Map<String, Object> rule = base(userId, tier, input, "alert");
        String market = Json.text(input.get("market"), "ALL").toUpperCase(Locale.ROOT);
        String category = Json.text(input.get("category"), "ALL").toUpperCase(Locale.ROOT);
        if (!"ALL".equals(market)) {
            market = market(market).code();
        }
        if (!"ALL".equals(category) && !EventCategory.fromCode(category).code().equals(category)) {
            throw new IllegalArgumentException("未知的事件类型");
        }
        rule.put("market", market);
        rule.put("category", category);
        rule.put("keyword", limited(input.get("keyword"), 60));
        rule.put("threshold", threshold(input, Rating.DEFAULT_ALERT_THRESHOLD));
        rules.put(rule);
    }

    public synchronized void saveWatch(String userId, PlanTier tier, Map<String, Object> input) {
        Market market = market(Json.text(input.get("market"), ""));
        String ticker = limited(input.get("ticker"), 16).toUpperCase(Locale.ROOT);
        if (!ticker.matches("[A-Z0-9.\\-]{1,16}")) {
            throw new IllegalArgumentException("请输入股票代码，例如 AAPL、7203 或 300750");
        }
        Map<String, Object> request = new LinkedHashMap<>(input);
        request.put("id", "w-" + market.code() + "-" + ticker);
        Map<String, Object> rule = base(userId, tier, request, "watchlist");
        rule.put("market", market.code());
        rule.put("ticker", ticker);
        rule.put("companyName", limited(input.get("companyName"), 120));
        rule.put("threshold", threshold(input, 0));
        rules.put(rule);
    }

    private Map<String, Object> base(String userId, PlanTier tier, Map<String, Object> input, String kind) {
        String id = Json.text(input.get("id"));
        List<Map<String, Object>> all = ordered(userId);
        Map<String, Object> existing = all.stream().filter(rule -> rule.get("id").equals(id)).findFirst().orElse(null);
        if (existing == null && all.size() >= tier.maxRules()) {
            throw new ForbiddenException("当前套餐最多 " + tier.maxRules() + " 条规则（提醒和自选合计）");
        }
        if (existing != null && !kind.equals(existing.get("kind"))) {
            throw new IllegalArgumentException("规则类型不匹配");
        }
        Map<String, Object> rule = new LinkedHashMap<>();
        rule.put("userId", userId);
        rule.put("id", existing != null || "watchlist".equals(kind) ? id : "a-" + UUID.randomUUID());
        rule.put("kind", kind);
        rule.put("enabled", Json.bool(input.get("enabled"), true));
        rule.put("createdAt", existing == null ? clock.instant().toString() : existing.get("createdAt"));
        return rule;
    }

    public synchronized void delete(String userId, String id) {
        rules.remove(rule -> userId.equals(rule.get("userId")) && rule.get("id").equals(id));
    }

    private static Market market(String code) {
        for (Market market : Market.values()) {
            if (market.code().equalsIgnoreCase(code)) {
                return market;
            }
        }
        throw new IllegalArgumentException("请选择市场");
    }

    private static int threshold(Map<String, Object> input, int fallback) {
        int value = Json.integer(input.get("threshold"), fallback);
        if (value < 0 || value > 100) {
            throw new IllegalArgumentException("优先级分数需在 0-100 之间");
        }
        return value;
    }

    private static String limited(Object value, int max) {
        String text = Json.text(value, "");
        if (text.length() > max) {
            throw new IllegalArgumentException("内容不能超过 " + max + " 个字符");
        }
        return text;
    }

    private static boolean sameSecurity(Map<String, Object> rule, EventSignal event) {
        return event.market().code().equals(rule.get("market")) && event.ticker().equalsIgnoreCase(String.valueOf(rule.get("ticker")));
    }

    /** Adds a trigger for each newly available event that matches a rule. Safe to call as often as needed. */
    private synchronized void sync(String userId, PlanTier tier) {
        List<Map<String, Object>> all = ordered(userId);
        Set<Object> active = activeIds(all, tier);
        List<Map<String, Object>> live = all.stream()
                .filter(rule -> active.contains(rule.get("id")) && Json.bool(rule.get("enabled"), true))
                .toList();
        if (live.isEmpty()) {
            return;
        }
        Instant oldest = clock.instant().minus(LOOKBACK);
        List<Map<String, Object>> existing = triggers.listByUser(userId);
        Set<Object> known = existing.stream().map(item -> item.get("id")).collect(Collectors.toSet());
        List<Map<String, Object>> added = new ArrayList<>();
        for (EventSignal event : platform.visibleEvents(tier)) {
            Instant availableAt = availableAt(event, tier);
            if (availableAt.isBefore(oldest)) {
                continue;
            }
            for (Map<String, Object> rule : live) {
                String id = rule.get("id") + ":" + event.id();
                Instant ruleStart = Json.instant(rule.get("createdAt")).minus(NEW_RULE_LOOKBACK);
                if (!known.contains(id) && !availableAt.isBefore(ruleStart) && matches(rule, event)) {
                    added.add(trigger(userId, id, rule, event, availableAt));
                }
            }
        }
        if (tier.paid()) {
            for (DealChange change : dealChanges.get()) {
                live.stream().filter(rule -> "watchlist".equals(rule.get("kind")) && sameSecurity(rule, change.event()))
                        .filter(rule -> !change.at().isBefore(oldest)
                                && !change.at().isBefore(Json.instant(rule.get("createdAt")).minus(NEW_RULE_LOOKBACK)))
                        .map(rule -> dealTrigger(userId, rule, change))
                        .filter(item -> !known.contains(item.get("id"))).forEach(added::add);
            }
        }
        if (added.isEmpty()) {
            return;
        }
        List<Map<String, Object>> kept = new ArrayList<>(existing);
        kept.addAll(added);
        kept.sort(Comparator.comparing((Map<String, Object> item) -> Json.instant(item.get("triggeredAt"))).reversed());
        long recent = kept.stream().filter(item -> !Json.instant(item.get("triggeredAt")).isBefore(oldest)).count();
        triggers.update(kept.subList(0, (int) Math.min(kept.size(), recent + MAX_OLDER_TRIGGERS)),
                item -> userId.equals(item.get("userId")));
    }

    private static Instant availableAt(EventSignal event, PlanTier tier) {
        Instant delayed = event.publishedAt().plus(tier.delay());
        return event.firstSeenAt().isAfter(delayed) ? event.firstSeenAt() : delayed;
    }

    private static boolean matches(Map<String, Object> rule, EventSignal event) {
        if (event.scoreBreakdown().total() < Json.integer(rule.get("threshold"), 0)) {
            return false;
        }
        if ("watchlist".equals(rule.get("kind"))) {
            return sameSecurity(rule, event);
        }
        String keyword = Json.text(rule.get("keyword"));
        return ("ALL".equals(rule.get("market")) || event.market().code().equals(rule.get("market")))
                && ("ALL".equals(rule.get("category")) || event.category().code().equals(rule.get("category")))
                && (keyword == null || PlatformService.matchesText(event, keyword));
    }

    private static Map<String, Object> trigger(String userId, String id, Map<String, Object> rule, EventSignal event,
                                               Instant availableAt) {
        int threshold = Json.integer(rule.get("threshold"), 0);
        List<String> reasons = new ArrayList<>();
        if ("watchlist".equals(rule.get("kind"))) {
            reasons.add("自选股票 " + event.ticker());
        } else {
            if (!"ALL".equals(rule.get("market"))) {
                reasons.add("市场：" + event.market().label());
            }
            if (!"ALL".equals(rule.get("category"))) {
                reasons.add("类型：" + event.category().label());
            }
            if (Json.text(rule.get("keyword")) != null) {
                reasons.add("关键词：" + rule.get("keyword"));
            }
        }
        if (threshold > 0) {
            reasons.add("优先级 " + event.scoreBreakdown().total() + " ≥ " + threshold);
        }
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("userId", userId);
        item.put("id", id);
        item.put("kind", rule.get("kind"));
        item.put("ruleId", rule.get("id"));
        item.put("eventId", event.id());
        item.put("market", event.market().code());
        item.put("ticker", event.ticker());
        item.put("companyName", event.companyName());
        item.put("eventLabel", event.classification().label());
        item.put("title", event.title());
        item.put("score", event.scoreBreakdown().total());
        item.put("rating", event.scoreBreakdown().rating().code());
        item.put("reasons", reasons);
        item.put("publishedAt", event.publishedAt().toString());
        item.put("triggeredAt", availableAt.toString());
        item.put("read", false);
        return item;
    }

    /** The score threshold of the rule is about new filings and does not apply to a deal that is being followed. */
    private static Map<String, Object> dealTrigger(String userId, Map<String, Object> rule, DealChange change) {
        Map<String, Object> item = trigger(userId, rule.get("id") + ":deal:" + change.key(), rule, change.event(), change.at());
        item.put("kind", "deal");
        item.put("eventLabel", String.join("、", change.labels()));
        item.put("details", change.details());
        List<String> reasons = new ArrayList<>(List.of("自选股票 " + change.event().ticker() + " 的交易有变化"));
        if (change.correction()) {
            reasons.add("更正此前发布的内容");
        }
        item.put("reasons", reasons);
        return item;
    }

    /** Whether the user watches this stock with an active entry. */
    public Predicate<EventSignal> watched(String userId, PlanTier tier) {
        List<Map<String, Object>> all = ordered(userId);
        Set<Object> active = activeIds(all, tier);
        List<Map<String, Object>> stocks = all.stream().filter(rule -> "watchlist".equals(rule.get("kind"))
                && active.contains(rule.get("id"))).toList();
        return event -> stocks.stream().anyMatch(rule -> sameSecurity(rule, event));
    }

    public Map<String, Object> triggers(String userId, PlanTier tier, Map<String, String> query) {
        sync(userId, tier);
        String kind = Json.text(query.get("kind"), "all");
        String text = Json.text(query.get("q"), "").toLowerCase(Locale.ROOT);
        int limit = Math.max(1, Math.min(100, Json.integer(query.get("limit"), 30)));
        int offset = Math.max(0, Json.integer(query.get("offset"), 0));
        List<Map<String, Object>> own = triggers.listByUser(userId).stream()
                .sorted(Comparator.comparing((Map<String, Object> item) -> Json.instant(item.get("triggeredAt"))).reversed())
                .toList();
        List<Map<String, Object>> filtered = own.stream()
                .filter(item -> "all".equals(kind) || kind.equals(item.get("kind")))
                .filter(item -> text.isEmpty() || (item.get("ticker") + " " + item.get("companyName") + " " + item.get("title")
                        + " " + item.get("eventLabel")).toLowerCase(Locale.ROOT).contains(text))
                .toList();
        int from = Math.min(offset, filtered.size());
        int to = Math.min(from + limit, filtered.size());
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("items", filtered.subList(from, to));
        payload.put("total", filtered.size());
        payload.put("hasNext", to < filtered.size());
        payload.put("unreadCount", own.stream().filter(item -> !Json.bool(item.get("read"), false)).count());
        return payload;
    }

    /** Triggers since a point in time that have not been mailed, oldest first. */
    public List<Map<String, Object>> unmailed(String userId, PlanTier tier, Instant since) {
        return triggeredSince(userId, tier, since).stream().filter(item -> item.get("mailedAt") == null).toList();
    }

    public List<Map<String, Object>> triggeredSince(String userId, PlanTier tier, Instant since) {
        sync(userId, tier);
        return triggers.listByUser(userId).stream()
                .filter(item -> !Json.instant(item.get("triggeredAt")).isBefore(since))
                .sorted(Comparator.comparing((Map<String, Object> item) -> Json.instant(item.get("triggeredAt"))))
                .toList();
    }

    public synchronized void markMailed(String userId, List<String> ids, Instant at) {
        List<Map<String, Object>> changed = triggers.listByUser(userId).stream()
                .filter(item -> ids.contains(item.get("id")))
                .peek(item -> item.put("mailedAt", at.toString()))
                .toList();
        triggers.update(changed, item -> false);
    }

    /** Marks one notification as read, or all of them when id is null. */
    public synchronized void markRead(String userId, String id) {
        List<Map<String, Object>> changed = triggers.listByUser(userId).stream()
                .filter(item -> id == null || id.equals(item.get("id")))
                .filter(item -> !Json.bool(item.get("read"), false))
                .peek(item -> item.put("read", true))
                .toList();
        triggers.update(changed, item -> false);
    }
}
