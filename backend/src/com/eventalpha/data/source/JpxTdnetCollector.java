package com.eventalpha.data.source;

import com.eventalpha.config.AppConfig;
import com.eventalpha.data.Json;
import com.eventalpha.data.store.JsonRecordStore;
import com.eventalpha.model.Market;
import com.eventalpha.model.RawDisclosure;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * TDnet's public English page. JPX's site terms do not allow commercial reuse, so this is for internal
 * trial use only; a paid release must switch to the licensed TDnet API.
 */
public class JpxTdnetCollector implements ExternalEventCollector {
    static final String COLLECTOR = "jpx";
    static final String SOURCE_NAME = "JPX TDnet";
    private static final String LIST_PATH = "/onsf/TDJFSearch_e/I_initial";
    private static final ZoneId TOKYO_ZONE = ZoneId.of("Asia/Tokyo");
    private static final DateTimeFormatter TDNET_TIME = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm");
    private static final Pattern ROW_START = Pattern.compile("<tr class=\"(?:odd|even)\">", Pattern.CASE_INSENSITIVE);
    private static final Pattern ROW_PATTERN = Pattern.compile(
            "<tr class=\"(?:odd|even)\">\\s*"
                    + "<td class=\"time\"[^>]*>(.*?)</td>\\s*"
                    + "<td class=\"code\"[^>]*>(.*?)</td>\\s*"
                    + "<td class=\"companyname\"[^>]*>(.*?)</td>\\s*"
                    + "<td class=\"sector\"[^>]*>(.*?)</td>\\s*"
                    + "<td class=\"title\"[^>]*>\\s*<a[^>]*href=\"([^\"]+)\"[^>]*>(.*?)</a>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL
    );

    private final SourceHttp http = new SourceHttp(500);
    private final String baseUrl;
    private final JsonRecordStore progress;

    public JpxTdnetCollector(AppConfig config) {
        this.progress = new JsonRecordStore(config.storageDir().resolve("jpx_progress.json"), "key");
        this.baseUrl = config.get("EVENT_ALPHA_JPX_BASE_URL", "https://www.release.tdnet.info");
    }

    @Override
    public String name() {
        return COLLECTOR;
    }

    @Override
    public Result collect(Predicate<RawDisclosure> known) throws Exception {
        Result page = parse(http.get(baseUrl + LIST_PATH, SourceHttp.DEFAULT_USER_AGENT, "text/html"));
        return withGapCheck(page, known);
    }

    /**
     * Only the first page of the list is read. When none of its rows is known although an earlier run already
     * stored newer rows of the same day, disclosures in between have moved to a later page.
     */
    Result withGapCheck(Result page, Predicate<RawDisclosure> known) {
        if (page.items().isEmpty()) {
            return page;
        }
        Instant saved = Json.instant(progress.find(item -> true).orElse(Map.of()).get("newest"));
        Instant newest = page.items().stream().map(RawDisclosure::publishedAt).max(Comparator.naturalOrder()).orElseThrow();
        Instant oldest = page.items().stream().map(RawDisclosure::publishedAt).min(Comparator.naturalOrder()).orElseThrow();
        List<String> warnings = new ArrayList<>(page.warnings());
        if (saved != null && oldest.isAfter(saved) && page.items().stream().noneMatch(known)
                && LocalDate.ofInstant(oldest, TOKYO_ZONE).equals(LocalDate.ofInstant(saved, TOKYO_ZONE))) {
            warnings.add("TDnet 首页全部是新公告，" + TDNET_TIME.format(saved.atZone(TOKYO_ZONE)) + " 到 "
                    + TDNET_TIME.format(oldest.atZone(TOKYO_ZONE)) + "（东京时间）之间可能有遗漏");
        }
        return new Result(page.items(), warnings, page.notice(),
                () -> progress.put(Map.of("key", COLLECTOR, "newest", newest.toString())));
    }

    Result parse(String html) {
        List<RawDisclosure> items = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        Matcher matcher = ROW_PATTERN.matcher(html);
        while (matcher.find()) {
            Instant publishedAt = parsePublishedAt(cleanHtml(matcher.group(1)));
            if (publishedAt == null) {
                continue;
            }
            items.add(build(cleanHtml(matcher.group(2)), cleanHtml(matcher.group(3)), cleanHtml(matcher.group(6)),
                    cleanHtml(matcher.group(4)), publishedAt, absoluteUrl(cleanHtml(matcher.group(5)))));
        }
        long rows = ROW_START.matcher(html).results().count();
        if (rows > items.size()) {
            warnings.add("TDnet 有 " + (rows - items.size()) + " 条无法解析，已跳过");
        }
        // Normal on weekends and holidays. The 14-day check also needs new events, so a changed page cannot pass it.
        String notice = rows == 0 ? "TDnet 页面没有公告；如果当天是交易日，请检查页面格式是否改变" : "";
        return new Result(items, warnings, notice, () -> { });
    }

    static RawDisclosure build(String code, String company, String title, String sector, Instant publishedAt, String url) {
        return new RawDisclosure(COLLECTOR, Market.JP, url.substring(url.lastIndexOf('/') + 1) + "|" + shortCode(code),
                shortCode(code), company, title, sector.isBlank() ? "" : "行业：" + sector, publishedAt,
                SOURCE_NAME, url, "", List.of(), "");
    }

    /** TDnet writes common stock as a 5-character code ending in 0; exchanges and users write 4 characters. */
    static String shortCode(String code) {
        return code.length() == 5 && code.endsWith("0") ? code.substring(0, 4) : code;
    }

    private static Instant parsePublishedAt(String value) {
        try {
            return LocalDateTime.parse(value, TDNET_TIME).atZone(TOKYO_ZONE).toInstant();
        } catch (DateTimeException exception) {
            return null;
        }
    }

    private String absoluteUrl(String value) {
        if (value.startsWith("http://") || value.startsWith("https://")) {
            return value;
        }
        return baseUrl + (value.startsWith("/") ? value : "/" + value);
    }

    private static String cleanHtml(String value) {
        return value.replaceAll("<[^>]+>", "")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .trim();
    }
}
