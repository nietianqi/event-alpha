package com.eventalpha.model;

import java.time.Instant;
import java.util.List;

/**
 * Facts exactly as the source reported them, before any classification.
 *
 * @param collector     short collector name, e.g. sec, jpx, cninfo, hkex
 * @param naturalKey    stable key from the source (accession number, PDF path)
 * @param formType      filing form for US events, otherwise empty
 * @param itemCodes     8-K item codes, otherwise empty
 * @param relatedParty  filing person for 13D-style forms, otherwise empty
 */
public record RawDisclosure(
        String collector,
        Market market,
        String naturalKey,
        String ticker,
        String companyName,
        String title,
        String summary,
        Instant publishedAt,
        String sourceName,
        String sourceUrl,
        String formType,
        List<String> itemCodes,
        String relatedParty
) {
    public RawDisclosure {
        ticker = clean(ticker);
        companyName = clean(companyName);
        title = clean(title);
        summary = clean(summary);
        formType = clean(formType);
        relatedParty = clean(relatedParty);
        itemCodes = List.copyOf(itemCodes);
        if (naturalKey == null || naturalKey.isBlank() || publishedAt == null) {
            throw new IllegalArgumentException("A disclosure needs a source key and a publication time");
        }
    }

    private static String clean(String value) {
        return value == null ? "" : value.replaceAll("\\s+", " ").trim();
    }

    public RawDisclosure withTicker(String nextTicker) {
        return new RawDisclosure(collector, market, naturalKey, nextTicker, companyName, title, summary, publishedAt,
                sourceName, sourceUrl, formType, itemCodes, relatedParty);
    }
}
