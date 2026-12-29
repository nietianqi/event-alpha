package com.eventalpha.web;

import com.eventalpha.billing.PlanTier;
import com.eventalpha.billing.SourceLicences;
import com.eventalpha.config.AppConfig;
import com.eventalpha.model.EventCategory;
import com.eventalpha.model.EventSignal;
import com.eventalpha.model.Market;
import com.eventalpha.model.Rating;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Pages for readers who arrive from a search engine: /events, /markets, /types, /stocks, /methods, robots.txt and sitemap.xml.
 *
 * <p>They show what a guest may see in the app, and only from sources that may be republished. Search engines are
 * let in once EVENT_ALPHA_PUBLIC_URL holds the real https address.
 */
public final class PublicSite {
    static final int PAGE_SIZE = 50;
    /** The sitemap format allows 50,000 addresses in one file. */
    private static final int SITEMAP_EVENTS = 40_000;
    private static final List<String> SECTIONS = List.of("/events", "/markets", "/types", "/stocks", "/methods");
    private static final Comparator<EventSignal> NEWEST =
            Comparator.comparing(EventSignal::publishedAt).thenComparing(EventSignal::id).reversed();

    /** A finished answer. location is set for redirects only. */
    public record Page(int status, String contentType, String body, boolean indexable, String location) {
    }

    /** What a list page is about. */
    record Topic(String path, String name, String intro, List<EventSignal> events) {
    }

    private final Clock clock;
    private final Supplier<List<EventSignal>> guestEvents;
    private final Supplier<List<EventSignal>> allEvents;
    private final List<String> collectors;
    private final boolean everySourceLicensed;
    private final String siteUrl;
    private final boolean launched;
    private final PublicPages pages;
    private final MethodsPage methods;

    /**
     * @param guestEvents what the free plan may see now, after its delay and inside its history
     * @param allEvents   everything stored, used only to tell "expired" from "never existed"
     * @param guestTerms  the reviewed terms as the free plan sees them, or null
     */
    public PublicSite(AppConfig config, Clock clock, Supplier<List<EventSignal>> guestEvents,
                      Supplier<List<EventSignal>> allEvents, Function<EventSignal, Map<String, Object>> guestTerms) {
        this.clock = clock;
        this.guestEvents = guestEvents;
        this.allEvents = allEvents;
        List<String> unlicensed = SourceLicences.unlicensed(config);
        this.everySourceLicensed = unlicensed.isEmpty();
        this.collectors = config.list("EVENT_ALPHA_COLLECTORS", SourceLicences.DEFAULT_COLLECTORS).stream()
                .filter(source -> !unlicensed.contains(source)).toList();
        this.siteUrl = config.get("EVENT_ALPHA_PUBLIC_URL", "http://localhost:5173").replaceAll("/+$", "");
        this.launched = isPublicAddress(siteUrl);
        this.pages = new PublicPages(siteUrl, launched, guestTerms);
        this.methods = new MethodsPage(config.integer("EVENT_ALPHA_INGEST_INTERVAL_SEC", 60, 15, 3600),
                config.integer("EVENT_ALPHA_ROUND_TRIP_COST_BPS", 30, 0, 1000));
    }

    private static boolean isPublicAddress(String url) {
        try {
            URI uri = URI.create(url);
            String host = uri.getHost();
            return "https".equals(uri.getScheme()) && host != null && host.contains(".") && !host.matches("[\\d.]+")
                    && !host.endsWith(".local") && !host.endsWith(".localhost");
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    public static boolean handles(String path) {
        return "/robots.txt".equals(path) || "/sitemap.xml".equals(path)
                || SECTIONS.stream().anyMatch(section -> path.equals(section) || path.startsWith(section + "/"));
    }

    /** Address of an event's page, or null when its source may not be republished. */
    public String pathOf(EventSignal event) {
        return republishable(event) ? eventPath(event) : null;
    }

    public Page page(String path, Map<String, String> query) {
        if ("/robots.txt".equals(path)) {
            return new Page(200, "text/plain; charset=utf-8", robots(), true, null);
        }
        if ("/sitemap.xml".equals(path)) {
            return new Page(200, "application/xml; charset=utf-8", sitemap(), true, null);
        }
        if (path.endsWith("/")) {
            return new Page(301, "text/plain; charset=utf-8", "", false, encodePath(path.replaceAll("/+$", "")));
        }
        if (MethodsPage.PATH.equals(path)) {
            return pages.article(MethodsPage.PATH, MethodsPage.TITLE, MethodsPage.INTRO, methods.html(markets()), markets());
        }
        String[] parts = path.substring(1).split("/", 3);
        List<EventSignal> events = events();
        if (parts[0].equals("events") && parts.length == 2) {
            return event(parts[1], events);
        }
        Topic topic = switch (parts[0]) {
            case "events" -> parts.length == 1 ? latest(events) : null;
            case "markets" -> parts.length == 2 ? market(parts[1], events) : null;
            case "types" -> parts.length == 2 ? type(parts[1], events) : null;
            case "stocks" -> parts.length == 3 ? stock(parts[1], parts[2], events) : null;
            default -> null;
        };
        int number = pageNumber(query.get("page"));
        if (topic == null || number < 1 || number > pageCount(topic)) {
            return pages.missing(404, "没有这个页面", "地址可能有误，或公告仍在免费版的 15 分钟延迟内。");
        }
        // A company with a single routine filing says nothing its event page does not.
        boolean indexable = !topic.events().isEmpty() && (!parts[0].equals("stocks") || worthIndexing(topic.events()));
        return pages.list(topic, number, pageCount(topic), indexable, markets());
    }

    private Page event(String id, List<EventSignal> events) {
        EventSignal event = events.stream().filter(item -> item.id().equals(id)).findFirst().orElse(null);
        if (event != null) {
            List<EventSignal> related = events.stream()
                    .filter(item -> !item.id().equals(id) && item.market() == event.market()
                            && item.ticker().equals(event.ticker())).limit(10).toList();
            return pages.event(event, related, indexable(event), markets());
        }
        Instant oldest = clock.instant().atZone(ZoneOffset.UTC).minusMonths(PlanTier.FREE.historyMonths()).toInstant();
        boolean expired = allEvents.get().stream().anyMatch(item -> item.id().equals(id) && republishable(item)
                && item.publishedAt().isBefore(oldest));
        return expired
                ? pages.missing(410, "这条公告已超出免费版的历史范围", "免费版可以查看最近 " + PlanTier.FREE.historyMonths()
                        + " 个月的公告，Pro 最长可查 " + PlanTier.PRO.historyMonths() + " 个月。")
                : pages.missing(404, "没有这个页面", "地址可能有误，或公告仍在免费版的 15 分钟延迟内。");
    }

    private List<EventSignal> events() {
        return guestEvents.get().stream().filter(this::republishable).sorted(NEWEST).toList();
    }

    private boolean republishable(EventSignal event) {
        return collectors.contains(event.raw().collector());
    }

    /**
     * Thousands of routine filings that repeat one stock phrase would drag the whole site down, so only deals,
     * buybacks and high-priority events are offered to search engines. Amendments repeat a page that exists already.
     */
    static boolean indexable(EventSignal event) {
        boolean focus = event.category() == EventCategory.M_AND_A || event.category() == EventCategory.BUYBACK
                || event.scoreBreakdown().total() >= Rating.DEFAULT_ALERT_THRESHOLD;
        // Form 425 is filed again for every press release and letter about the same deal.
        return focus && !"425".equals(event.raw().formType()) && !event.classification().manualReview() && !event.classification().correction()
                && !event.raw().formType().endsWith("/A") && !event.companyName().isEmpty();
    }

    private static boolean worthIndexing(List<EventSignal> events) {
        return events.size() > 1 && events.stream().anyMatch(PublicSite::indexable);
    }

    // --- Topics ------------------------------------------------------------------------------------------

    private static Topic latest(List<EventSignal> events) {
        return new Topic("/events", "最新上市公司公告事件",
                "从官方披露渠道整理的上市公司公告，按发布时间排列，每条都附官方原文链接。", events);
    }

    private Topic market(String slug, List<EventSignal> events) {
        return markets().stream().filter(market -> slug(market.code()).equals(slug)).findFirst()
                .map(market -> new Topic(marketPath(market), market.label() + "上市公司公告",
                        market.label() + "市场的公司公告，来源为 " + market.source() + "，按发布时间排列。",
                        events.stream().filter(event -> event.market() == market).toList()))
                .orElse(null);
    }

    private static Topic type(String slug, List<EventSignal> events) {
        return Stream.of(EventCategory.values()).filter(category -> slug(category.code()).equals(slug)).findFirst()
                .map(category -> new Topic(typePath(category), category.label() + "公告", Glossary.of(category),
                        events.stream().filter(event -> event.category() == category).toList()))
                .orElse(null);
    }

    private static Topic stock(String marketSlug, String ticker, List<EventSignal> events) {
        List<EventSignal> own = events.stream().filter(event -> hasTicker(event)
                && slug(event.market().code()).equals(marketSlug) && event.ticker().equalsIgnoreCase(ticker)).toList();
        if (own.isEmpty()) {
            return null;
        }
        EventSignal newest = own.get(0);
        String name = newest.companyName() + "（" + newest.ticker() + "）";
        return new Topic(stockPath(newest), name + "公告", name + "最近 " + PlanTier.FREE.historyMonths()
                + " 个月的公告，来源为 " + newest.raw().sourceName() + "。", own);
    }

    private List<Market> markets() {
        return Stream.of(Market.values()).filter(market -> collectors.contains(switch (market) {
            case US -> "sec";
            case JP -> "jpx";
            case CN -> "cninfo";
            case HK -> "hkex";
        })).toList();
    }

    // --- Addresses ---------------------------------------------------------------------------------------

    static String eventPath(EventSignal event) {
        return "/events/" + event.id();
    }

    static String marketPath(Market market) {
        return "/markets/" + slug(market.code());
    }

    static String typePath(EventCategory category) {
        return "/types/" + slug(category.code());
    }

    static String stockPath(EventSignal event) {
        return "/stocks/" + slug(event.market().code()) + "/" + encode(event.ticker());
    }

    /** SEC filers without a listed stock carry a placeholder instead of a ticker. */
    static boolean hasTicker(EventSignal event) {
        return !event.ticker().isEmpty() && !event.ticker().startsWith("CIK");
    }

    private static String slug(String code) {
        return code.toLowerCase(Locale.ROOT).replace('_', '-');
    }

    private static String encode(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static String encodePath(String path) {
        return Stream.of(path.split("/")).map(PublicSite::encode).collect(Collectors.joining("/"));
    }

    private static int pageNumber(String text) {
        if (text == null) {
            return 1;
        }
        return text.matches("[1-9]\\d{0,5}") ? Integer.parseInt(text) : 0;
    }

    private static int pageCount(Topic topic) {
        return Math.max(1, (topic.events().size() + PAGE_SIZE - 1) / PAGE_SIZE);
    }

    // --- Files for crawlers ------------------------------------------------------------------------------

    private String robots() {
        if (!launched) {
            return "# EVENT_ALPHA_PUBLIC_URL is not a public https address yet\nUser-agent: *\nDisallow: /\n";
        }
        // The home page is drawn in the browser from these three. They also carry sources that may not be republished,
        // so they open only when every enabled source is licensed.
        String home = everySourceLicensed
                ? "Allow: /api/dashboard\nAllow: /api/brief\nAllow: /api/v1/ingestion/status\n" : "";
        return "User-agent: *\n" + home + "Disallow: /api/\n\nSitemap: " + siteUrl + "/sitemap.xml\n";
    }

    private String sitemap() {
        Map<String, Instant> urls = new LinkedHashMap<>();
        if (launched) {
            List<EventSignal> events = events();
            urls.put("/", null);
            urls.put(MethodsPage.PATH, null);
            List<Topic> topics = new ArrayList<>(List.of(latest(events)));
            markets().forEach(market -> topics.add(market(slug(market.code()), events)));
            Stream.of(EventCategory.values()).forEach(category -> topics.add(type(slug(category.code()), events)));
            topics.stream().filter(topic -> !topic.events().isEmpty())
                    .forEach(topic -> urls.put(topic.path(), topic.events().get(0).publishedAt()));
            events.stream().filter(PublicSite::hasTicker)
                    .collect(Collectors.groupingBy(PublicSite::stockPath, LinkedHashMap::new, Collectors.toList()))
                    .entrySet().stream().filter(entry -> worthIndexing(entry.getValue())).limit(9_000)
                    .forEach(entry -> urls.put(entry.getKey(), entry.getValue().get(0).publishedAt()));
            events.stream().filter(PublicSite::indexable).limit(SITEMAP_EVENTS)
                    .forEach(event -> urls.put(eventPath(event), PublicPages.modifiedAt(event)));
        }
        StringBuilder xml = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\">\n");
        urls.forEach((path, time) -> {
            xml.append("<url><loc>").append(PublicPages.escape(siteUrl + path)).append("</loc>");
            if (time != null) {
                xml.append("<lastmod>").append(time).append("</lastmod>");
            }
            xml.append("</url>\n");
        });
        return xml.append("</urlset>\n").toString();
    }
}
