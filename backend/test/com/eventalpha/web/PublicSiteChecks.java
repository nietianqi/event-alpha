package com.eventalpha.web;

import com.eventalpha.config.AppConfig;
import com.eventalpha.data.source.EventClassifier;
import com.eventalpha.data.store.EventHistoryStore;
import com.eventalpha.model.Classification;
import com.eventalpha.model.EventSignal;
import com.eventalpha.model.Market;
import com.eventalpha.model.RawDisclosure;
import com.eventalpha.web.PublicSite.Page;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Search-engine pages keep to the free plan's limits and to sources that may be republished. */
public final class PublicSiteChecks {
    private static final Instant NOW = Instant.parse("2026-12-28T12:00:00Z");
    private static final String SITE = "https://alpha.example.com";

    private PublicSiteChecks() {
    }

    public static void main(String[] args) {
        run();
        System.out.println("PASS");
    }

    public static void run() {
        EventSignal deal = event("sec", Market.US, "ACME", "Acme <script>alert(1)</script> & Co", "SC TO-T", 60);
        EventSignal routine = event("sec", Market.US, "ACME", "Acme", "8-K", 120);
        EventSignal amended = event("sec", Market.US, "ACME", "Acme", "SC TO-T/A", 90);
        EventSignal lonely = event("sec", Market.US, "BRK/B", "Lonely", "8-K", 130);
        EventSignal japan = event("jpx", Market.JP, "7203", "Toyota", "", 60);
        EventSignal expired = event("sec", Market.US, "OLD", "Old", "SC TO-T", 60 * 24 * 120);
        EventSignal delayed = event("sec", Market.US, "NEW", "New", "SC TO-T", 5);
        List<EventSignal> guest = List.of(deal, routine, amended, lonely, japan);
        List<EventSignal> all = List.of(deal, routine, amended, lonely, japan, expired, delayed);
        PublicSite site = site(Map.of("EVENT_ALPHA_PUBLIC_URL", SITE + "/"), guest, all);

        Page page = get(site, "/events/" + deal.id());
        check(page.status() == 200 && page.indexable(), "a deal page is offered to search engines");
        check(!page.body().contains("<script>alert"), "issuer text is escaped, also inside structured data");
        check(page.body().contains("<link rel=\"canonical\" href=\"" + SITE + "/events/" + deal.id() + "\">"), "canonical");
        check(page.body().contains("href=\"" + deal.raw().sourceUrl() + "\""), "links to the official filing");
        check(!get(site, "/events/" + routine.id()).indexable(), "a routine filing stays out of the index");
        check(!get(site, "/events/" + amended.id()).indexable(), "so does an amendment");
        check(!PublicSite.indexable(event("sec", Market.US, "ACME", "Acme", "425", 60)), "nor one of many letters about a deal");
        check(PublicSite.indexable(event("sec", Market.US, "ACME", "Acme", "DEFM14A", 60)), "a merger proxy is offered");
        check(get(site, "/events/" + delayed.id()).status() == 404, "a delayed event is not revealed");
        check(get(site, "/events/" + expired.id()).status() == 410, "an event past the free history is gone");
        check(get(site, "/events/nothing").status() == 404, "unknown event");

        Map<String, Object> reviewed = Map.of("kindLabel", "并购 / 要约", "fieldCount", 3, "opensAt", "2027-01-09T15:00:00Z",
                "fields", List.of(Map.of("label", "要约截止日", "value", "2027-02-01", "quote", "<b>expires</b>")),
                "deal", Map.of("cash", 10.0, "endDate", "2027-02-01", "annualized", 0.2028));
        String terms = get(new PublicSite(AppConfig.of(Map.of("EVENT_ALPHA_PUBLIC_URL", SITE), Path.of("unused")),
                Clock.fixed(NOW, ZoneOffset.UTC), () -> guest, () -> all, event -> reviewed), "/events/" + deal.id()).body();
        check(terms.contains("满 72 小时后免费开放") && terms.contains("&lt;b&gt;expires"), "open terms with escaped quotes, the rest later");
        check(terms.contains("20.28%") && terms.contains("<dd>10</dd>") && !terms.contains("盈亏平衡"), "free figures only");

        check(get(site, "/events/" + japan.id()).status() == 404, "an unlicensed source has no page");
        check(site.pathOf(japan) == null && site.pathOf(deal) != null, "and the app does not link to one");
        check(get(site, "/markets/jp").status() == 404, "nor a market page");
        check(!get(site, "/events").body().contains("Toyota"), "nor a place in the lists");
        check(!get(site, "/sitemap.xml").body().contains(japan.id()), "nor in the sitemap");
        check(!get(site, "/robots.txt").body().contains("Allow: /api/"), "its headlines are not opened through the API");
        PublicSite licensed = site(Map.of("EVENT_ALPHA_PUBLIC_URL", SITE, "EVENT_ALPHA_LICENSED_SOURCES", "jpx,cninfo"), guest, all);
        check(get(licensed, "/events/" + japan.id()).status() == 200, "a licensed source has pages");
        check(get(licensed, "/robots.txt").body().contains("Allow: /api/dashboard"), "and the home page can be drawn");

        String sitemap = get(site, "/sitemap.xml").body();
        check(sitemap.contains(SITE + "/events/" + deal.id() + "<"), "the deal is listed");
        check(sitemap.contains(SITE + "/stocks/us/ACME<") && !sitemap.contains("BRK"), "companies with several events are listed");
        for (EventSignal hidden : List.of(routine, amended, expired, delayed)) {
            check(!sitemap.contains(hidden.id()), "only indexable pages are listed");
        }
        check(get(site, "/stocks/us/BRK/B").status() == 200 && !get(site, "/stocks/us/BRK/B").indexable(), "a slash in a ticker works");
        check(get(site, "/stocks/us/acme").body().contains(SITE + "/stocks/us/ACME\""), "one canonical address per company");
        check("/types/m-and-a".equals(get(site, "/types/m-and-a/").location()), "trailing slash redirects");
        check(get(site, "/types/dividend").status() == 200 && !get(site, "/types/dividend").indexable(), "empty lists stay out");
        check(get(site, "/types/unknown").status() == 404, "unknown type");

        Page methods = get(site, "/methods");
        check(methods.indexable() && sitemap.contains(SITE + "/methods<"), "the methods page is public");
        for (String id : List.of("sources", "priority", "terms", "spread", "break-even", "progress", "performance")) {
            check(methods.body().contains("id=\"" + id + "\""), "the app links to " + id);
        }
        check(methods.body().contains("不低于 80 分") && methods.body().contains("每 60 秒") && methods.body().contains("30 个基点")
                && methods.body().contains("满 72 小时"), "values come from the code");
        check(methods.body().contains("SEC") && !methods.body().contains("巨潮"), "only sources that may be published");

        List<EventSignal> many = new ArrayList<>();
        for (int index = 0; index < PublicSite.PAGE_SIZE + 1; index++) {
            many.add(event("sec", Market.US, "T" + index, "Company " + index, "SC TO-T", 100 + index));
        }
        PublicSite busy = site(Map.of("EVENT_ALPHA_PUBLIC_URL", SITE), many, many);
        check(get(busy, "/events").body().contains("href=\"/events?page=2\""), "older events are reachable by links");
        Page second = busy.page("/events", Map.of("page", "2"));
        check(second.indexable() && second.body().contains("canonical\" href=\"" + SITE + "/events?page=2\""), "page 2 is its own page");
        for (String wrong : List.of("3", "0", "-1", "x", "99999999999")) {
            check(busy.page("/events", Map.of("page", wrong)).status() == 404, "page " + wrong);
        }

        for (String address : List.of("http://localhost:5173", "https://localhost", "http://alpha.example.com", "https://192.168.1.5", "not a url")) {
            PublicSite closed = site(Map.of("EVENT_ALPHA_PUBLIC_URL", address), guest, all);
            check(get(closed, "/robots.txt").body().contains("Disallow: /\n"), address + " keeps search engines out");
            check(!get(closed, "/events/" + deal.id()).indexable(), address + " marks pages noindex");
        }
    }

    private static PublicSite site(Map<String, String> settings, List<EventSignal> guest, List<EventSignal> all) {
        return new PublicSite(AppConfig.of(settings, Path.of("unused")), Clock.fixed(NOW, ZoneOffset.UTC), () -> guest, () -> all,
                event -> null);
    }

    private static Page get(PublicSite site, String path) {
        check(PublicSite.handles(path), path + " is handled");
        return site.page(path, Map.of());
    }

    private static EventSignal event(String collector, Market market, String ticker, String company, String form, int minutesAgo) {
        List<String> items = "8-K".equals(form) ? List.of("2.02") : List.of();
        Instant published = NOW.minus(Duration.ofMinutes(minutesAgo));
        RawDisclosure raw = new RawDisclosure(collector, market, ticker + form + minutesAgo, ticker, company,
                form.isEmpty() ? "Notice of tender offer" : form, "", published, "Source",
                "https://www.sec.gov/" + minutesAgo, form, items, "");
        Classification classification = EventClassifier.classify(raw);
        return new EventSignal(EventHistoryStore.eventId(raw), raw, classification, EventClassifier.score(classification), 1,
                published, EventSignal.BASIS_LIVE, published, "first_seen", "hash");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
