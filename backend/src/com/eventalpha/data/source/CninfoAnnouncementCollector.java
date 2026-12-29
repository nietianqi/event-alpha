package com.eventalpha.data.source;

import com.eventalpha.config.AppConfig;
import com.eventalpha.data.Json;
import com.eventalpha.data.store.JsonRecordStore;
import com.eventalpha.model.Market;
import com.eventalpha.model.RawDisclosure;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/** CNINFO announcement search, Shenzhen column. No public commercial licence is known, so keep it out of paid plans. */
public class CninfoAnnouncementCollector implements ExternalEventCollector {
    static final String COLLECTOR = "cninfo";
    static final String SOURCE_NAME = "巨潮资讯";
    private static final String FILE_BASE_URL = "https://www.cninfo.com.cn/";
    private static final ZoneId SHANGHAI_ZONE = ZoneId.of("Asia/Shanghai");
    /** The service returns at most 30 rows a page whatever size is requested. */
    private static final int PAGE_SIZE = 30;
    private static final int MAX_PAGES = 200;
    private static final int MAX_CATCH_UP_DAYS = 7;

    private final SourceHttp http = new SourceHttp(400);
    private final String baseUrl;
    private final Clock clock;
    private final JsonRecordStore progress;

    public CninfoAnnouncementCollector(AppConfig config, Clock clock) {
        this.clock = clock;
        this.progress = new JsonRecordStore(config.storageDir().resolve("cninfo_progress.json"), "key");
        this.baseUrl = config.get("EVENT_ALPHA_CNINFO_BASE_URL", "https://www.cninfo.com.cn");
    }

    @Override
    public String name() {
        return COLLECTOR;
    }

    /**
     * A page of known rows ends the scan only when the previous scan was complete. After a failed page the
     * known rows may hide missing ones, so the list is then read to its end, from the last complete day on.
     */
    @Override
    public Result collect(Predicate<RawDisclosure> known) throws Exception {
        LocalDate today = LocalDate.ofInstant(clock.instant(), SHANGHAI_ZONE);
        Map<String, Object> state = progress.find(item -> true).orElse(Map.of());
        String savedDay = Json.text(state.get("completeDay"));
        LocalDate completeDay = savedDay == null ? today : LocalDate.parse(savedDay);
        // Saved before the first request, so an interrupted scan is recognised after a restart as well.
        boolean trusted = Json.bool(state.get("complete"), false);
        progress.put(Map.of("key", COLLECTOR, "complete", false, "completeDay", completeDay.toString()));

        List<String> warnings = new ArrayList<>();
        LocalDate from = completeDay.minusDays(1);
        if (from.isBefore(today.minusDays(MAX_CATCH_UP_DAYS))) {
            from = today.minusDays(MAX_CATCH_UP_DAYS);
            warnings.add("巨潮停采超过 " + MAX_CATCH_UP_DAYS + " 天，" + from + " 之前的公告没有补采");
        }
        LinkedHashMap<String, RawDisclosure> items = new LinkedHashMap<>();
        for (int page = 1; page <= MAX_PAGES; page++) {
            List<Map<String, Object>> rows;
            try {
                rows = fetch(page, from, today);
            } catch (IOException exception) {
                if (page == 1) {
                    throw exception;
                }
                warnings.add("巨潮第 " + page + " 页采集失败，下次从头补采");
                return new Result(List.copyOf(items.values()), warnings);
            }
            boolean sawNew = false;
            for (Map<String, Object> row : rows) {
                RawDisclosure raw = toDisclosure(row);
                if (raw != null) {
                    sawNew |= !known.test(raw) && !items.containsKey(raw.naturalKey());
                    items.putIfAbsent(raw.naturalKey(), raw);
                }
            }
            if (rows.size() < PAGE_SIZE || trusted && !sawNew) {
                return new Result(List.copyOf(items.values()), warnings, "", () -> progress.put(
                        Map.of("key", COLLECTOR, "complete", true, "completeDay", today.toString())));
            }
        }
        warnings.add("巨潮已到翻页上限，更早的公告可能没有采集到");
        return new Result(List.copyOf(items.values()), warnings);
    }

    private List<Map<String, Object>> fetch(int page, LocalDate from, LocalDate today) throws Exception {
        String url = baseUrl + "/new/hisAnnouncement/query";
        Map<String, String> form = new LinkedHashMap<>();
        form.put("pageNum", String.valueOf(page));
        form.put("pageSize", String.valueOf(PAGE_SIZE));
        form.put("tabName", "fulltext");
        form.put("column", "szse");
        for (String unused : List.of("plate", "stock", "searchkey", "secid", "category", "trade", "sortName", "sortType")) {
            form.put(unused, "");
        }
        form.put("seDate", from + "~" + today);
        form.put("isHLtitle", "true");
        String body = form.entrySet().stream()
                .map(entry -> entry.getKey() + "=" + URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
        String json = http.send(HttpRequest.newBuilder(URI.create(url))
                .header("User-Agent", "Mozilla/5.0 (compatible; " + SourceHttp.DEFAULT_USER_AGENT + ")")
                .header("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                .header("X-Requested-With", "XMLHttpRequest")
                .header("Referer", baseUrl + "/new/commonUrl?url=disclosure/list/notice")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)), url);
        return Json.maps(Json.map(MiniJsonParser.parse(json)).get("announcements"));
    }

    private static RawDisclosure toDisclosure(Map<String, Object> row) {
        String ticker = Json.text(row.get("secCode"));
        String title = Json.text(row.get("announcementTitle"));
        String path = Json.text(row.get("adjunctUrl"));
        long time = Json.longValue(row.get("announcementTime"), 0);
        if (ticker == null || title == null || path == null || time <= 0) {
            return null;
        }
        return build(ticker, Json.text(row.get("secName"), ""), title.replaceAll("</?em>", ""),
                Instant.ofEpochMilli(time), FILE_BASE_URL + path);
    }

    static RawDisclosure build(String ticker, String company, String title, Instant publishedAt, String url) {
        return new RawDisclosure(COLLECTOR, Market.CN, url.substring(url.lastIndexOf('/') + 1) + "|" + ticker,
                ticker, company, title, "", publishedAt, SOURCE_NAME, url, "", List.of(), "");
    }
}
