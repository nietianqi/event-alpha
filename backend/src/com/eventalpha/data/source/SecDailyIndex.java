package com.eventalpha.data.source;

import com.eventalpha.data.Json;
import com.eventalpha.model.RawDisclosure;
import java.io.IOException;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * EDGAR's daily index lists every filing of a finished day. Comparing it with the stored events finds what
 * the "latest filings" feed missed, whatever the reason was.
 */
final class SecDailyIndex {
    static final ZoneId NEW_YORK = ZoneId.of("America/New_York");
    private static final DateTimeFormatter ACCEPTED = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final Pattern INDEX_FILE = Pattern.compile("master\\.(\\d{8})\\.idx");
    private static final Pattern FILING_PATH = Pattern.compile("edgar/data/(\\d+)/(\\d{10}-\\d{2}-\\d{6})\\.txt");
    private static final Pattern PARTY = Pattern.compile("^(FILER|SUBJECT COMPANY|FILED BY|REPORTING-OWNER|ISSUER):\\s*$");
    private static final Pattern HEADER_FIELD = Pattern.compile("^\\s*([A-Z][A-Z -]+):\\s+(\\S.*?)\\s*$");
    private static final Pattern ACCEPTANCE = Pattern.compile("<ACCEPTANCE-DATETIME>\\s*(\\d{14})");
    private static final int NEW_QUARTER_DAYS = 5;
    /** Headers of filings with many parties are long, but the documents that follow are not needed. */
    private static final int HEADER_BYTES = 64 * 1024;
    /** The header names 8-K items in words only. Each entry is the start of the official item title. */
    private static final Map<String, String> ITEM_CODES = itemCodes();

    private final SourceHttp http;
    private final String baseUrl;
    private final String userAgent;

    SecDailyIndex(SourceHttp http, String baseUrl, String userAgent) {
        this.http = http;
        this.baseUrl = baseUrl;
        this.userAgent = userAgent;
    }

    record Filing(String form, String accession, List<String> ciks) {
    }

    /** Days between the two dates (inclusive) that have an index, oldest first. Weekends and holidays have none. */
    List<LocalDate> publishedDays(LocalDate from, LocalDate to) throws IOException, InterruptedException {
        Set<String> folders = new LinkedHashSet<>();
        for (LocalDate day = from; !day.isAfter(to); day = day.plusDays(1)) {
            folders.add(folder(day));
        }
        TreeMap<LocalDate, Boolean> days = new TreeMap<>();
        for (String folder : folders) {
            String json;
            try {
                json = http.get(folder + "index.json", userAgent, "application/json");
            } catch (SourceHttp.HttpStatusException exception) {
                // A quarter's folder does not exist until its first business day has been indexed.
                boolean newQuarter = folder.equals(folder(to)) && !folder.equals(folder(to.minusDays(NEW_QUARTER_DAYS)));
                if (newQuarter && (exception.status() == 404 || exception.status() == 403)) {
                    continue;
                }
                throw exception;
            }
            // The list is there but empty until the first day of a new quarter has been indexed.
            if (!(Json.map(Json.map(parse(json)).get("directory")).get("item") instanceof List<?> files)) {
                throw new IOException("每日索引目录格式无法识别");
            }
            for (Map<String, Object> file : Json.maps(files)) {
                Matcher name = INDEX_FILE.matcher(Json.text(file.get("name"), ""));
                if (name.matches()) {
                    LocalDate day = LocalDate.parse(name.group(1), DateTimeFormatter.BASIC_ISO_DATE);
                    if (!day.isBefore(from) && !day.isAfter(to)) {
                        days.put(day, true);
                    }
                }
            }
        }
        return List.copyOf(days.keySet());
    }

    private static Object parse(String json) throws IOException {
        try {
            return MiniJsonParser.parse(json);
        } catch (IllegalArgumentException exception) {
            throw new IOException("每日索引目录格式无法识别", exception);
        }
    }

    private String folder(LocalDate day) {
        return baseUrl + "/Archives/edgar/daily-index/" + day.getYear() + "/QTR" + (day.getMonthValue() + 2) / 3 + "/";
    }

    List<Filing> filings(LocalDate day, List<String> formPrefixes) throws IOException, InterruptedException {
        String text = http.get(folder(day) + "master." + day.format(DateTimeFormatter.BASIC_ISO_DATE) + ".idx",
                userAgent, "text/plain");
        if (!text.contains("CIK|Company Name|Form Type|")) {
            throw new IOException(day + " 的每日索引格式无法识别");
        }
        Map<String, Filing> output = new LinkedHashMap<>();
        for (String line : text.split("\\R")) {
            String[] columns = line.split("\\|");
            Matcher path = FILING_PATH.matcher(line);
            if (columns.length < 5 || formPrefixes.stream().noneMatch(columns[2]::startsWith) || !path.find()) {
                continue;
            }
            output.computeIfAbsent(path.group(2), accession -> new Filing(columns[2], accession, new ArrayList<>()))
                    .ciks().add(path.group(1));
        }
        return List.copyOf(output.values());
    }

    /**
     * A form about another company, such as a tender offer or a 13D, is stored for that company only, so one known party is enough. Every other form
     * is stored once for each company that filed it.
     */
    boolean stored(Filing filing, Predicate<RawDisclosure> known) {
        Predicate<String> knownFor = cik -> {
            RawDisclosure probe = SecFilings.build(filing.form(), cik, "", "", null, "", Instant.EPOCH, pageUrl(cik, filing.accession()));
            return known.test(probe);
        };
        return filing.form().matches("(SC|425|25-).*")
                ? filing.ciks().stream().anyMatch(knownFor) : filing.ciks().stream().allMatch(knownFor);
    }

    /** The same address the feed uses, so an event found both ways is one version. */
    private String pageUrl(String cik, String accession) {
        return baseUrl + "/Archives/edgar/data/" + cik + "/" + accession.replace("-", "") + "/" + accession + "-index.htm";
    }

    /** Reads one filing's header. Returns an empty list when it has no company that the event can belong to. */
    List<RawDisclosure> read(Filing filing, Function<String, String> tickers) throws IOException, InterruptedException {
        String text = http.getUpTo(baseUrl + "/Archives/edgar/data/" + filing.ciks().get(0) + "/" + filing.accession() + ".txt",
                userAgent, HEADER_BYTES);
        return parseHeader(filing, text, tickers);
    }

    private record Party(String role, String[] nameAndCik) {
    }

    List<RawDisclosure> parseHeader(Filing filing, String text, Function<String, String> tickers) {
        Matcher acceptance = ACCEPTANCE.matcher(text);
        Instant acceptedAt;
        try {
            acceptedAt = acceptance.find()
                    ? LocalDateTime.parse(acceptance.group(1), ACCEPTED).atZone(NEW_YORK).toInstant() : null;
        } catch (DateTimeException exception) {
            acceptedAt = null;
        }
        if (acceptedAt == null) {
            return List.of();
        }
        int end = text.indexOf("<DOCUMENT>");
        List<Party> parties = new ArrayList<>();
        StringBuilder items = new StringBuilder();
        for (String line : (end < 0 ? text : text.substring(0, end)).split("\\R")) {
            Matcher party = PARTY.matcher(line);
            Matcher field = HEADER_FIELD.matcher(line);
            if (party.matches()) {
                parties.add(new Party(party.group(1), new String[2]));
            } else if (field.matches() && "ITEM INFORMATION".equals(field.group(1))) {
                items.append(item(field.group(2))).append('\n');
            } else if (field.matches() && !parties.isEmpty()) {
                String[] current = parties.get(parties.size() - 1).nameAndCik();
                if ("COMPANY CONFORMED NAME".equals(field.group(1))) {
                    current[0] = field.group(2);
                } else if ("CENTRAL INDEX KEY".equals(field.group(1))) {
                    current[1] = field.group(2);
                }
            }
        }
        List<Party> named = parties.stream().filter(party -> party.nameAndCik()[0] != null
                && party.nameAndCik()[1] != null && party.nameAndCik()[1].matches("\\d{1,10}")).toList();
        String filers = String.join("、", named.stream().filter(party -> "FILED BY".equals(party.role()))
                .map(party -> party.nameAndCik()[0]).toList());
        List<RawDisclosure> output = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Party party : named) {
            String cik = String.valueOf(Long.parseLong(party.nameAndCik()[1]));
            if (("SUBJECT COMPANY".equals(party.role()) || "FILER".equals(party.role())) && seen.add(cik)) {
                output.add(SecFilings.build(filing.form(), cik, party.nameAndCik()[0], filers, tickers.apply(cik),
                        items.toString(), acceptedAt, pageUrl(cik, filing.accession())));
            }
        }
        return output;
    }

    private static String item(String title) {
        String normalized = normalize(title);
        return ITEM_CODES.entrySet().stream().filter(entry -> normalized.startsWith(entry.getKey())).findFirst()
                .map(entry -> "Item " + entry.getValue() + ": " + title).orElse(title);
    }

    private static String normalize(String title) {
        return title.toLowerCase(Locale.ROOT).replaceAll("[^a-z]+", " ").trim();
    }

    private static Map<String, String> itemCodes() {
        Map<String, String> output = new LinkedHashMap<>();
        for (String entry : List.of(
                "1.01 Entry into a Material Definitive Agreement", "1.02 Termination of a Material Definitive Agreement",
                "1.03 Bankruptcy or Receivership", "1.04 Mine Safety", "1.05 Material Cybersecurity Incidents",
                "2.01 Completion of Acquisition or Disposition of Assets", "2.02 Results of Operations and Financial Condition",
                "2.03 Creation of a Direct Financial Obligation", "2.04 Triggering Events That Accelerate",
                "2.05 Cost", "2.06 Material Impairment", "3.01 Notice of Delisting", "3.02 Unregistered Sale",
                "3.03 Material Modification", "4.01 Changes in Registrant s Certifying Accountant", "4.02 Non Reliance",
                "5.01 Changes in Control", "5.02 Departure of Directors", "5.03 Amendments to Articles",
                "5.04 Temporary Suspension of Trading", "5.05 Amendments to the Registrant s Code of Ethics",
                "5.06 Change in Shell Company Status", "5.07 Submission of Matters to a Vote",
                "5.08 Shareholder", "6.01 ABS Informational", "6.02 Change of Servicer", "6.03 Change in Credit Enhancement",
                "6.04 Failure to Make a Required Distribution", "6.05 Securities Act Updating", "7.01 Regulation FD",
                "8.01 Other Events", "9.01 Financial Statements and Exhibits")) {
            output.put(normalize(entry.substring(5)), entry.substring(0, 4));
        }
        return output;
    }
}
