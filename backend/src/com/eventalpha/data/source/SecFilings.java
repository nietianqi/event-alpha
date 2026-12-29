package com.eventalpha.data.source;

import com.eventalpha.model.Market;
import com.eventalpha.model.RawDisclosure;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Turns SEC listing fields into disclosures; shared by the live collector and the old snapshot import. */
final class SecFilings {
    static final String COLLECTOR = "sec";
    static final String SOURCE_NAME = "SEC EDGAR";
    private static final Pattern URL_KEY = Pattern.compile("/data/(\\d+)/(?:\\d+/)?(\\d{10}-\\d{2}-\\d{6})");
    private static final Pattern ITEM = Pattern.compile("Item\\s+(\\d+\\.\\d{2})\\s*:?\\s*([^<\\n]*)");

    private SecFilings() {
    }

    /** Placeholder used while no exchange ticker is known for a filer. */
    static String placeholderTicker(String cik) {
        return "CIK" + "0".repeat(Math.max(0, 10 - cik.length())) + cik;
    }

    /** Returns null when the link does not contain a CIK and an accession number. */
    static RawDisclosure build(String formType, String cik, String companyName, String relatedParty, String ticker,
                               String summaryHtml, Instant publishedAt, String url) {
        Matcher key = URL_KEY.matcher(url);
        if (!key.find()) {
            return null;
        }
        String subjectCik = cik == null ? key.group(1) : String.valueOf(Long.parseLong(cik));
        List<String> descriptions = new ArrayList<>();
        Set<String> codes = new LinkedHashSet<>();
        Matcher item = ITEM.matcher(summaryHtml == null ? "" : summaryHtml);
        while (item.find()) {
            if (codes.add(item.group(1))) {
                descriptions.add("Item " + item.group(1) + " " + item.group(2).trim());
            }
        }
        List<String> headline = descriptions.stream().filter(text -> !text.startsWith("Item 9.01")).limit(2).toList();
        String title = headline.isEmpty() ? formType : formType + " · " + String.join("；", headline);
        return new RawDisclosure(COLLECTOR, Market.US, key.group(2) + "|" + subjectCik,
                ticker == null ? placeholderTicker(subjectCik) : ticker,
                companyName, title, String.join("；", descriptions), publishedAt, SOURCE_NAME, url,
                formType, List.copyOf(codes), relatedParty);
    }

    static String cikFromUrl(String url) {
        Matcher key = URL_KEY.matcher(url);
        return key.find() ? key.group(1) : null;
    }
}
