package com.eventalpha.data.source;

import com.eventalpha.config.AppConfig;
import com.eventalpha.data.Json;
import com.eventalpha.data.store.EventHistoryStore;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A failed page, a restart or a gap in the live list must never lose a filing for good. */
public final class CollectorChecks {
    private static final Instant START = Instant.parse("2026-12-28T15:00:00Z");

    private CollectorChecks() {
    }

    public static void run() throws Exception {
        secFailedPageIsRetried();
        secLongOutageIsFilledFromTheIndex();
        secHeaderNamesTheTarget();
        secFormatsMatchRealFiles();
        cninfoFailedPageIsRetried();
        emptyTdnetPageIsNotAFailure();
    }

    private static void secFailedPageIsRetried() throws Exception {
        try (Site site = new Site()) {
            site.filings(1, 120, START.minusSeconds(86_400));
            Run run = new Run("sec", site);
            run.once(START);
            equal(120L, run.events(), "the first scan reads both pages");

            // 150 new filings: page 1 arrives, page 2 fails.
            site.filings(121, 150, START.plusSeconds(3600));
            site.failingPath = "start=100";
            run.once(START.plusSeconds(4000));
            equal(220L, run.events(), "page 1 is stored");
            equal("warning", run.source().get("status"), "the gap is reported");

            run.restart();
            run.once(START.plusSeconds(4060));
            equal("warning", run.source().get("status"), "and still reported while the page keeps failing");
            site.failingPath = null;
            run.once(START.plusSeconds(4120));
            equal(270L, run.events(), "page 2 is collected although page 1 was already known");
            equal("ok", run.source().get("status"), "the warning ends with the gap");

            site.requests.clear();
            run.once(START.plusSeconds(4180));
            equal(0L, site.requests.stream().filter(url -> url.contains("start=100")).count(), "a complete scan stops early again");
            run.close();
        }
    }

    private static void secLongOutageIsFilledFromTheIndex() throws Exception {
        try (Site site = new Site()) {
            Run run = new Run("sec", site);
            site.filings(1, 5, Instant.parse("2026-12-23T15:00:00Z"));
            // Filing 900 never shows up in the live list. The 25th is a holiday without an index.
            site.index.put("20261224", "1900|Missed Corp|8-K|20261224|edgar/data/1900/0000000000-26-000900.txt\n"
                    + "1901|Fund|N-PX|20261224|edgar/data/1901/0000000000-26-000901.txt\n");
            site.failingPath = "0000000000-26-000900.txt";
            run.once(START);
            equal(5L, run.events(), "the header cannot be read yet");
            equal("warning", run.source().get("status"), "which is reported");
            site.failingPath = null;
            run.once(START.plusSeconds(60));
            equal(6L, run.events(), "the filing is added from the daily index, other forms are not");
            var event = run.store.latestEvents().stream().filter(item -> item.companyName().equals("MISSED CORP")).findFirst().orElseThrow();
            equal("2026-12-24T14:05:06Z", event.publishedAt().toString(), "acceptance time is New York time");
            equal(List.of("2.01", "9.01"), event.raw().itemCodes(), "item names are turned into codes");
            equal(START.plusSeconds(60).toString(), event.firstSeenAt().toString(), "first capture is when we really got it");

            Map<String, Object> day = SecEdgarAtomCollector.comparedDays(run.config.storageDir(), 14).get(0);
            equal(List.of("2026-12-24", 1L, 1L, true), List.of(day.get("day"), Json.longValue(day.get("listed"), 0),
                    Json.longValue(day.get("addedFromIndex"), 0), day.get("complete")), "the comparison is on record");

            site.requests.clear();
            run.restart();
            run.once(START.plusSeconds(120));
            equal(0L, site.requests.stream().filter(url -> url.endsWith(".idx")).count(), "a finished day is not read again");
            run.close();
        }
    }

    private static void secHeaderNamesTheTarget() {
        SecDailyIndex index = new SecDailyIndex(new SourceHttp(0), "https://www.sec.gov", "test");
        String header = "<ACCEPTANCE-DATETIME>20260701160000\nCONFORMED SUBMISSION TYPE:\tSC TO-T\n\n"
                + "SUBJECT COMPANY:\n\n\tCOMPANY DATA:\n\t\tCOMPANY CONFORMED NAME:\t\t\tTARGET INC\n\t\tCENTRAL INDEX KEY:\t\t\t0000001234\n"
                + "\tFORMER COMPANY:\n\t\tFORMER CONFORMED NAME:\tOLD NAME\n\n"
                + "FILED BY:\n\n\tCOMPANY DATA:\n\t\tCOMPANY CONFORMED NAME:\t\t\tBIDDER LTD\n\t\tCENTRAL INDEX KEY:\t\t\t0000005678\n</SEC-HEADER>\n<DOCUMENT>";
        var items = index.parseHeader(new SecDailyIndex.Filing("SC TO-T", "0000000000-26-000001", List.of("5678", "1234")),
                header, cik -> "1234".equals(cik) ? "TGT" : null);
        equal(1, items.size(), "one event, for the target");
        equal("TGT", items.get(0).ticker(), "the target's ticker");
        equal("BIDDER LTD", items.get(0).relatedParty(), "the bidder is the related party");
        equal("2026-07-01T20:00:00Z", items.get(0).publishedAt().toString(), "summer time");
        equal("https://www.sec.gov/Archives/edgar/data/1234/000000000026000001/0000000000-26-000001-index.htm",
                items.get(0).sourceUrl(), "same address as in the live list");
        equal(0, index.parseHeader(new SecDailyIndex.Filing("8-K", "0000000000-26-000001", List.of("1")), "<html>", cik -> null).size(),
                "an unknown page gives nothing");
    }

    /**
     * Lines from the SEC's index of 31 December 2018, the header of Roche's 2025 offer for 89bio, and the
     * folder list of a quarter that has just begun.
     */
    private static void secFormatsMatchRealFiles() throws Exception {
        try (Site site = new Site()) {
            SecDailyIndex index = new SecDailyIndex(new SourceHttp(0), site.url(), "test");
            site.files.put("/2018/QTR4/master.20181231.idx", "Description:           Daily Index of EDGAR Dissemination Feed\n"
                    + "Last Data Received:    Dec 31, 2018\nComments:              webmaster@sec.gov\n"
                    + "Anonymous FTP:         ftp://ftp.sec.gov/edgar/\n\nCIK|Company Name|Form Type|Date Filed|File Name\n"
                    + "-".repeat(80) + "\n1000275|ROYAL BANK OF CANADA|424B2|20181231|edgar/data/1000275/0001140361-18-046093.txt\n"
                    + "1000694|NOVAVAX INC|8-K|20181231|edgar/data/1000694/0001144204-18-066755.txt\n");
            equal(List.of(new SecDailyIndex.Filing("8-K", "0001144204-18-066755", List.of("1000694"))),
                    index.filings(java.time.LocalDate.parse("2018-12-31"), List.of("8-K", "425")), "a real index");

            site.files.put("/2027/QTR1/index.json", "{\"directory\":{\"item\":[],\"name\":\"daily-index/2027/QTR1/\",\"parent-dir\":\"../\"}}");
            java.time.LocalDate newYear = java.time.LocalDate.parse("2027-01-01");
            equal(List.of(), index.publishedDays(newYear, newYear), "a new quarter starts with an empty list");
        }
        SecDailyIndex index = new SecDailyIndex(new SourceHttp(0), "https://www.sec.gov", "test");
        var items = index.parseHeader(new SecDailyIndex.Filing("SC TO-T", "0001193125-25-226730", List.of("904566", "1785173")),
                "<SEC-HEADER>0001193125-25-226730.hdr.sgml : 20251001\n<ACCEPTANCE-DATETIME>20251001160157\n"
                        + "ACCESSION NUMBER:\t\t0001193125-25-226730\nCONFORMED SUBMISSION TYPE:\tSC TO-T\nPUBLIC DOCUMENT COUNT:\t\t24\n"
                        + "FILED AS OF DATE:\t\t20251001\nDATE AS OF CHANGE:\t\t20251001\nGROUP MEMBERS:\t\tBLUEFIN MERGER SUBSIDIARY, INC.\n\n"
                        + "SUBJECT COMPANY:\t\n\n\tCOMPANY DATA:\t\n\t\tCOMPANY CONFORMED NAME:\t\t\t89bio, Inc.\n\t\tCENTRAL INDEX KEY:\t\t\t0001785173\n\n"
                        + "FILED BY:\t\t\n\n\tCOMPANY DATA:\t\n\t\tCOMPANY CONFORMED NAME:\t\t\tROCHE HOLDINGS INC\n\t\tCENTRAL INDEX KEY:\t\t\t0000904566\n</SEC-HEADER>",
                cik -> null);
        equal(1, items.size(), "one target");
        equal("89bio, Inc.", items.get(0).companyName(), "named by the header");
        equal("ROCHE HOLDINGS INC", items.get(0).relatedParty(), "with its bidder");
        equal("2025-10-01T20:01:57Z", items.get(0).publishedAt().toString(), "acceptance time");
    }

    private static void cninfoFailedPageIsRetried() throws Exception {
        try (Site site = new Site()) {
            site.notices = 40;
            Run run = new Run("cninfo", site);
            run.once(START);
            equal(40L, run.events(), "both pages");
            site.notices = 110;
            site.failingPath = "pageNum=2";
            run.once(START.plusSeconds(60));
            equal(70L, run.events(), "page 1 is stored");
            site.failingPath = null;
            run.restart();
            run.once(START.plusSeconds(120));
            equal(110L, run.events(), "the pages behind the known one are collected");
            site.requests.clear();
            run.once(START.plusSeconds(180));
            equal(1, site.requests.size(), "then one page is enough again");

            // Two days without collection: the window starts at the last complete day.
            run.once(START.plusSeconds(2 * 86_400));
            check(site.requests.get(1).contains("seDate=2026-12-27%7E2026-12-30"), "missed days are included: " + site.requests);
            run.close();
        }
    }

    private static void emptyTdnetPageIsNotAFailure() throws IOException {
        JpxTdnetCollector gaps = new JpxTdnetCollector(AppConfig.of(Map.of(), Files.createTempDirectory("jpx")));
        gaps.withGapCheck(tdnet("a", "2026-12-28T01:00:00Z"), raw -> false).commit().run();
        equal(1, gaps.withGapCheck(tdnet("b", "2026-12-28T06:00:00Z"), raw -> false).warnings().size(), "rows in between are missing");
        equal(0, gaps.withGapCheck(tdnet("b", "2026-12-28T06:00:00Z"), raw -> true).warnings().size(), "a known row joins the pages");
        equal(0, gaps.withGapCheck(tdnet("c", "2026-12-29T01:00:00Z"), raw -> false).warnings().size(), "a new day starts a new list");

        JpxTdnetCollector collector = new JpxTdnetCollector(AppConfig.of(Map.of(), Files.createTempDirectory("jpx")));
        equal(0, collector.parse("<html></html>").warnings().size(), "weekends are normal");
        check(!collector.parse("<html></html>").notice().isEmpty(), "but shown");
        equal(1, collector.parse("<tr class=\"odd\"><td>changed</td>").warnings().size(), "unreadable rows are a warning");
    }

    private static ExternalEventCollector.Result tdnet(String key, String at) {
        return new ExternalEventCollector.Result(List.of(JpxTdnetCollector.build("13010", "x", "x", "", Instant.parse(at),
                "https://example.com/" + key + ".pdf")), List.of());
    }

    /** Collector, event store and polling as in production, with a clock set for each run. */
    private static final class Run {
        private final String source;
        private final AppConfig config;
        private Instant now = START;
        private EventHistoryStore store;
        private IngestionService service;

        private Run(String source, Site site) throws IOException {
            this.source = source;
            Path storage = Files.createTempDirectory("event-alpha-collector");
            this.config = AppConfig.of(Map.of("EVENT_ALPHA_SEC_BASE_URL", site.url(), "EVENT_ALPHA_CNINFO_BASE_URL", site.url(),
                    "EVENT_ALPHA_SEC_CONTACT", "Test test@example.com"), storage);
            open();
        }

        private void open() {
            Clock clock = new Clock() {
                @Override
                public Instant instant() {
                    return now;
                }

                @Override
                public java.time.ZoneId getZone() {
                    return ZoneOffset.UTC;
                }

                @Override
                public Clock withZone(java.time.ZoneId zone) {
                    return this;
                }
            };
            store = new EventHistoryStore(config.storageDir(), clock);
            service = new IngestionService(List.of("sec".equals(source) ? new SecEdgarAtomCollector(config, clock)
                    : new CninfoAnnouncementCollector(config, clock)), store, config);
        }

        private void once(Instant at) {
            now = at;
            service.runOnce();
        }

        private void restart() {
            close();
            open();
        }

        private void close() {
            store.close();
        }

        private long events() {
            return store.latestEvents().size();
        }

        private Map<String, Object> source() {
            return Json.maps(service.status().get("sources")).get(0);
        }
    }

    private static final class Site implements AutoCloseable {
        private static final Pattern START_AT = Pattern.compile("start=(\\d+)");
        private static final Pattern PAGE = Pattern.compile("pageNum=(\\d+)");
        private final HttpServer http = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        private final List<String> requests = new ArrayList<>();
        /** Newest first, like the real list. */
        private final List<String> entries = new ArrayList<>();
        private final Map<String, String> index = new java.util.TreeMap<>();
        private final Map<String, String> files = new java.util.HashMap<>();
        private volatile String failingPath;
        private volatile int notices;

        private Site() throws IOException {
            http.createContext("/", exchange -> {
                String target = exchange.getRequestURI() + "?" + new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                target = target.endsWith("?") ? target.substring(0, target.length() - 1) : target;
                requests.add(target);
                String answer = answer(target);
                boolean failing = failingPath != null && target.contains(failingPath);
                byte[] body = answer == null ? new byte[0] : answer.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(failing ? 503 : answer == null ? 404 : 200, body.length == 0 ? -1 : body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
            http.start();
        }

        private String url() {
            return "http://127.0.0.1:" + http.getAddress().getPort();
        }

        private void filings(int first, int count, Instant from) {
            for (int number = first; number < first + count; number++) {
                String accession = String.format("0000000000-26-%06d", number);
                entries.add(0, "<entry><title>8-K - Company " + number + " (0000001234) (Filer)</title><link href=\"" + url()
                        + "/Archives/edgar/data/1234/" + accession.replace("-", "") + "/" + accession + "-index.htm\"/>"
                        + "<summary>Item 8.01: Other Events</summary><updated>" + from.plusSeconds(number * 30L) + "</updated></entry>");
            }
        }

        private String answer(String target) {
            for (Map.Entry<String, String> file : files.entrySet()) {
                if (target.endsWith(file.getKey())) {
                    return file.getValue();
                }
            }
            if (target.contains("company_tickers")) {
                return "{\"0\":{\"cik_str\":1234,\"ticker\":\"ACME\"}}";
            }
            if (target.contains("getcurrent")) {
                int from = target.endsWith("type=8-K") ? Math.min(number(START_AT, target), entries.size()) : entries.size();
                return "<feed xmlns=\"http://www.w3.org/2005/Atom\">"
                        + String.join("", entries.subList(from, Math.min(from + 100, entries.size()))) + "</feed>";
            }
            if (target.endsWith("/daily-index/2026/QTR4/index.json")) {
                Function<String, String> file = day -> "{\"name\":\"master." + day + ".idx\"},{\"name\":\"form." + day + ".idx\"}";
                return "{\"directory\":{\"item\":[{\"name\":\"company.20261223.idx\"}"
                        + index.keySet().stream().map(day -> "," + file.apply(day)).reduce("", String::concat) + "]}}";
            }
            for (Map.Entry<String, String> day : index.entrySet()) {
                if (target.endsWith("master." + day.getKey() + ".idx")) {
                    return "Description: Daily Index\n\nCIK|Company Name|Form Type|Date Filed|File Name\n-----\n" + day.getValue();
                }
            }
            if (target.endsWith("0000000000-26-000900.txt")) {
                return "<SEC-DOCUMENT>\n<ACCEPTANCE-DATETIME>20261224090506\nCONFORMED SUBMISSION TYPE:\t8-K\n"
                        + "ITEM INFORMATION:\t\tCompletion of Acquisition or Disposition of Assets\n"
                        + "ITEM INFORMATION:\t\tFinancial Statements and Exhibits\n\nFILER:\n\n\tCOMPANY DATA:\t\n"
                        + "\t\tCOMPANY CONFORMED NAME:\t\t\tMISSED CORP\n\t\tCENTRAL INDEX KEY:\t\t\t0000001900\n</SEC-HEADER>\n<DOCUMENT>";
            }
            if (target.contains("hisAnnouncement")) {
                int from = (number(PAGE, target) - 1) * 30;
                List<String> rows = new ArrayList<>();
                for (int row = from; row < Math.min(from + 30, notices); row++) {
                    int id = notices - row;
                    rows.add("{\"secCode\":\"300001\",\"secName\":\"x\",\"announcementTitle\":\"t" + id
                            + "\",\"adjunctUrl\":\"f/" + id + ".PDF\",\"announcementTime\":" + START.toEpochMilli() + "}");
                }
                return "{\"announcements\":[" + String.join(",", rows) + "]}";
            }
            return null;
        }

        private static int number(Pattern pattern, String text) {
            Matcher matcher = pattern.matcher(text);
            return matcher.find() ? Integer.parseInt(matcher.group(1)) : 0;
        }

        @Override
        public void close() {
            http.stop(0);
        }
    }

    private static void equal(Object expected, Object actual, String message) {
        check(expected.equals(actual), message + ": expected " + expected + " but was " + actual);
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
