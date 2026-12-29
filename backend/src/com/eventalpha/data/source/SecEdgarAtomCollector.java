package com.eventalpha.data.source;

import com.eventalpha.config.AppConfig;
import com.eventalpha.data.Json;
import com.eventalpha.data.store.JsonRecordStore;
import com.eventalpha.model.RawDisclosure;
import java.io.IOException;
import java.io.StringReader;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

/**
 * SEC EDGAR filings for the forms that carry corporate events.
 *
 * <p>The "latest filings" feed is read back to the newest filing of the last <em>complete</em> scan. Stopping
 * at the first known page would lose filings: when page 2 fails after page 1 was stored, page 1 is known on
 * the next run although everything behind it is still missing. The scan position is saved, so this also holds
 * after a restart. Finished days are then checked against EDGAR's daily index.
 */
public class SecEdgarAtomCollector implements ExternalEventCollector {
    /** The feed matches by prefix, so each entry also returns its amendments. SC 13D became SCHEDULE 13D in 2024. */
    private static final List<String> FORM_TYPES =
            List.of("8-K", "SCHEDULE 13D", "SC TO", "SC 14D9", "SC 13E3",
                    "PREM14", "DEFM14", "425", "S-4", "25-NSE");
    private static final String PROGRESS_FILE = "sec_progress.json";
    private static final String DAY_KEY = "day-";
    private static final int PAGE_SIZE = 100;
    private static final int MAX_PAGES = 10;
    /** SEC allows 10 requests a second; this stays well below it. */
    private static final long MIN_INTERVAL_MILLIS = 200;
    /** Filings do not always appear in exact order of acceptance. */
    private static final Duration OVERLAP = Duration.ofMinutes(15);
    private static final int MAX_BACKFILL_DAYS = 30;
    private static final int BACKFILL_PER_RUN = 50;
    private static final Duration INDEX_CHECK_INTERVAL = Duration.ofHours(1);
    private static final Pattern TITLE = Pattern.compile("^(.+?) - (.+) \\((\\d{1,10})\\) \\(([^()]+)\\)$");

    private final SourceHttp http = new SourceHttp(MIN_INTERVAL_MILLIS);
    private final String baseUrl;
    private final String userAgent;
    private final boolean contactConfigured;
    private final SecTickerDirectory tickers;
    private final SecDailyIndex dailyIndex;
    private final Clock clock;
    private final int backfillDays;
    /** One record per form with the scan position, one for the last checked index day, one for a known gap. */
    private final JsonRecordStore progress;
    private final Set<String> unusableFilings = new HashSet<>();
    private Instant nextIndexCheck = Instant.MIN;

    public SecEdgarAtomCollector(AppConfig config, Clock clock) {
        this.clock = clock;
        this.baseUrl = config.get("EVENT_ALPHA_SEC_BASE_URL", "https://www.sec.gov");
        String contact = config.get("EVENT_ALPHA_SEC_CONTACT");
        this.contactConfigured = contact != null;
        this.userAgent = contactConfigured ? "EventAlpha " + contact : SourceHttp.DEFAULT_USER_AGENT;
        this.tickers = new SecTickerDirectory(config.storageDir().resolve("sec_company_tickers.json"),
                baseUrl + "/files/company_tickers.json");
        this.dailyIndex = new SecDailyIndex(http, baseUrl, userAgent);
        this.backfillDays = config.integer("EVENT_ALPHA_SEC_BACKFILL_DAYS", 7, 1, MAX_BACKFILL_DAYS);
        this.progress = new JsonRecordStore(config.storageDir().resolve(PROGRESS_FILE), "key");
    }

    @Override
    public String name() {
        return SecFilings.COLLECTOR;
    }

    @Override
    public Result collect(Predicate<RawDisclosure> known) throws Exception {
        List<String> warnings = new ArrayList<>();
        if (!contactConfigured) {
            warnings.add("未填写 SEC 联系信息（EVENT_ALPHA_SEC_CONTACT），SEC 可能拒绝访问");
        }
        String tickerWarning = tickers.refresh(http, userAgent);
        if (tickerWarning != null) {
            warnings.add(tickerWarning);
        }

        LinkedHashMap<String, RawDisclosure> items = new LinkedHashMap<>();
        List<Map<String, Object>> updates = new ArrayList<>();
        IOException failure = null;
        int failedForms = 0;
        for (String form : FORM_TYPES) {
            try {
                collectForm(form, items, warnings, updates);
            } catch (IOException exception) {
                failure = exception;
                failedForms++;
                warnings.add(form + " 采集失败：" + (exception.getMessage() == null ? "网络连接失败" : exception.getMessage()));
            }
        }
        if (failedForms == FORM_TYPES.size()) {
            throw refusedWithoutContact(failure)
                    ? new IOException("SEC 拒绝访问（403）。请填写 EVENT_ALPHA_SEC_CONTACT：公司名加真实联系邮箱", failure)
                    : failure;
        }
        backfill(known, items, warnings, updates);
        return new Result(List.copyOf(items.values()), warnings, "", () -> progress.update(updates, item -> false));
    }

    private boolean refusedWithoutContact(IOException failure) {
        return !contactConfigured && failure instanceof SourceHttp.HttpStatusException status && status.status() == 403;
    }

    private void collectForm(String form, Map<String, RawDisclosure> items, List<String> warnings,
                             List<Map<String, Object>> updates) throws Exception {
        Instant completeUntil = Json.instant(saved(form).get("completeUntil"));
        Instant newest = completeUntil;
        for (int page = 0; page < MAX_PAGES; page++) {
            String url = baseUrl + "/cgi-bin/browse-edgar?action=getcurrent&owner=include&output=atom&count=" + PAGE_SIZE
                    + "&start=" + page * PAGE_SIZE + "&type=" + URLEncoder.encode(form, StandardCharsets.UTF_8);
            Page parsed = parse(http.get(url, userAgent, "application/atom+xml"));
            boolean reachedLastScan = false;
            for (RawDisclosure raw : parsed.items()) {
                items.putIfAbsent(raw.naturalKey(), raw);
                newest = newest == null || raw.publishedAt().isAfter(newest) ? raw.publishedAt() : newest;
                reachedLastScan |= completeUntil != null && raw.publishedAt().isBefore(completeUntil.minus(OVERLAP));
            }
            if (parsed.unreadable() > 0) {
                warnings.add(form + " 有 " + parsed.unreadable() + " 条无法解析，已跳过");
            }
            if (parsed.entryCount() < PAGE_SIZE || reachedLastScan) {
                if (newest != null) {
                    updates.add(Map.of("key", form, "completeUntil", newest.toString()));
                }
                return;
            }
        }
        // The feed does not reach back any further, so the rest can only come from the daily index.
        updates.add(Map.of("key", form, "completeUntil", newest.toString()));
        updates.add(Map.of("key", "gap", "until", today().toString()));
        warnings.add(form + " 已到翻页上限，更早的公告等待每日索引补齐");
    }

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), SecDailyIndex.NEW_YORK);
    }

    private Map<String, Object> saved(String key) {
        return progress.find(item -> key.equals(item.get("key"))).orElse(Map.of());
    }

    /** Checks finished days one after another. A day counts as done only when none of its filings is missing. */
    private void backfill(Predicate<RawDisclosure> known, Map<String, RawDisclosure> items, List<String> warnings,
                          List<Map<String, Object>> updates) throws InterruptedException {
        LocalDate today = today();
        String savedDay = Json.text(saved("index").get("checkedUntil"));
        LocalDate checkedUntil = savedDay == null ? today.minusDays(backfillDays + 1L) : LocalDate.parse(savedDay);
        String gap = Json.text(saved("gap").get("until"));
        if (gap != null && checkedUntil.isBefore(LocalDate.parse(gap))) {
            warnings.add("SEC 实时列表有缺口，等待 " + gap + " 及之前的每日索引补齐");
        }
        if (checkedUntil.isBefore(today.minusDays(MAX_BACKFILL_DAYS))) {
            warnings.add("SEC 停采超过 " + MAX_BACKFILL_DAYS + " 天，" + checkedUntil + " 之后的部分公告不会自动补齐");
            checkedUntil = today.minusDays(MAX_BACKFILL_DAYS + 1L);
        }
        if (clock.instant().isBefore(nextIndexCheck) || !checkedUntil.isBefore(today.minusDays(1))) {
            return;
        }
        LocalDate done = checkedUntil;
        int budget = BACKFILL_PER_RUN;
        int unreadable = 0;
        boolean unfinished = false;
        try {
            for (LocalDate day : dailyIndex.publishedDays(checkedUntil.plusDays(1), today.minusDays(1))) {
                List<SecDailyIndex.Filing> listed = dailyIndex.filings(day, FORM_TYPES);
                List<SecDailyIndex.Filing> missing = listed.stream()
                        .filter(filing -> !unusableFilings.contains(filing.accession()))
                        .filter(filing -> !dailyIndex.stored(filing, raw -> known.test(raw) || items.containsKey(raw.naturalKey())))
                        .toList();
                int added = 0;
                int skipped = 0;
                for (SecDailyIndex.Filing filing : missing.subList(0, Math.min(budget, missing.size()))) {
                    List<RawDisclosure> found = dailyIndex.read(filing, tickers::ticker);
                    found.forEach(raw -> items.putIfAbsent(raw.naturalKey(), raw));
                    if (found.isEmpty()) {
                        unusableFilings.add(filing.accession());
                        skipped++;
                    } else {
                        added++;
                    }
                }
                unreadable += skipped;
                budget -= missing.size();
                updates.add(dayRecord(day, listed.size(), added, skipped, budget >= 0));
                if (budget < 0) {
                    warnings.add(day + " 的 SEC 公告正在补采，还差 " + -budget + " 份");
                    unfinished = true;
                    break;
                }
                done = day;
            }
        } catch (IOException exception) {
            unfinished = true;
            warnings.add("SEC 每日索引核对失败，下次重试：" + (exception.getMessage() == null ? "网络连接失败" : exception.getMessage()));
        }
        if (unreadable > 0) {
            warnings.add("SEC 每日索引中有 " + unreadable + " 份公告缺少公司或时间，已跳过");
        }
        if (!unfinished) {
            nextIndexCheck = clock.instant().plus(INDEX_CHECK_INTERVAL);
        }
        if (done.isAfter(checkedUntil)) {
            updates.add(Map.of("key", "index", "checkedUntil", done.toString()));
        }
    }

    /** The result of comparing one day with the official index; a day can take several runs. */
    private Map<String, Object> dayRecord(LocalDate day, int listed, int added, int skipped, boolean complete) {
        Map<String, Object> earlier = saved(DAY_KEY + day);
        Map<String, Object> output = new LinkedHashMap<>();
        output.put("key", DAY_KEY + day);
        output.put("day", day.toString());
        output.put("listed", listed);
        output.put("addedFromIndex", Json.integer(earlier.get("addedFromIndex"), 0) + added);
        output.put("unreadable", Json.integer(earlier.get("unreadable"), 0) + skipped);
        output.put("complete", complete);
        output.put("checkedAt", clock.instant().toString());
        return output;
    }

    /** Compared days, newest first. */
    public static List<Map<String, Object>> comparedDays(Path storageDir, int limit) {
        return new JsonRecordStore(storageDir.resolve(PROGRESS_FILE), "key").list(item -> item.get("day") != null).stream()
                .sorted(Comparator.comparing((Map<String, Object> item) -> String.valueOf(item.get("day"))).reversed())
                .limit(limit).toList();
    }

    record Page(List<RawDisclosure> items, int entryCount, int unreadable) {
    }

    private record Entry(String form, String company, String cik, String role, String summary, String updated, String url) {
    }

    Page parse(String xml) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        Document document = factory.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
        NodeList nodes = document.getElementsByTagNameNS("*", "entry");

        List<Entry> entries = new ArrayList<>();
        Map<String, String> filers = new LinkedHashMap<>();
        int unreadable = 0;
        for (int index = 0; index < nodes.getLength(); index++) {
            Element element = (Element) nodes.item(index);
            Matcher title = TITLE.matcher(childText(element, "title"));
            if (!title.matches()) {
                unreadable++;
                continue;
            }
            Entry entry = new Entry(title.group(1).trim(), title.group(2).trim(), title.group(3), title.group(4),
                    childText(element, "summary"), childText(element, "updated"), link(element));
            // A 13D or tender offer is listed once for the target and once for each filer. Keep the target.
            if (entry.role().equalsIgnoreCase("Filed by") || entry.role().equalsIgnoreCase("Reporting")) {
                filers.merge(accession(entry.url()), entry.company(), (left, right) -> left + "、" + right);
            } else {
                entries.add(entry);
            }
        }

        List<RawDisclosure> items = new ArrayList<>();
        for (Entry entry : entries) {
            Instant publishedAt = parseInstant(entry.updated());
            RawDisclosure raw = publishedAt == null ? null : SecFilings.build(entry.form(), entry.cik(), entry.company(),
                    filers.getOrDefault(accession(entry.url()), ""), tickers.ticker(entry.cik()),
                    entry.summary(), publishedAt, entry.url());
            if (raw == null) {
                unreadable++;
            } else {
                items.add(raw);
            }
        }
        return new Page(items, nodes.getLength(), unreadable);
    }

    private static String accession(String url) {
        int slash = url.lastIndexOf('/');
        return url.substring(slash + 1);
    }

    private static Instant parseInstant(String value) {
        try {
            return OffsetDateTime.parse(value).toInstant();
        } catch (DateTimeException exception) {
            return null;
        }
    }

    private static String link(Element entry) {
        NodeList links = entry.getElementsByTagNameNS("*", "link");
        return links.getLength() == 0 ? "" : ((Element) links.item(0)).getAttribute("href");
    }

    private static String childText(Element parent, String localName) {
        NodeList nodes = parent.getElementsByTagNameNS("*", localName);
        return nodes.getLength() == 0 ? "" : nodes.item(0).getTextContent().trim();
    }
}
