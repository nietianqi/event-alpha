package com.eventalpha.terms;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Wordings modelled on real filings. The names and figures are made up. */
public final class TermExtractorChecks {
    private TermExtractorChecks() {
    }

    public static void run() {
        expect("Purchaser will acquire all outstanding shares at a price of $24.50 per share, net to the seller in cash, without interest. "
                        + "The Offer and withdrawal rights will expire at one minute after 11:59 p.m., New York City time, on January 28, 2027.",
                Map.of("CASH_PER_SHARE", 24.5, "TENDER_EXPIRY", "2027-01-28"));
        expect("Each share will be converted into the right to receive $12.00 in cash per share and 0.4215 shares of Buyer common stock for each share held. "
                        + "The parties anticipate closing the merger in the second half of 2027.",
                Map.of("CASH_PER_SHARE", 12.0, "EXCHANGE_RATIO", 0.4215, "EXPECTED_CLOSE", "2027-12-31"));
        expect("The transaction is expected to be completed by the end of March 2027.", Map.of("EXPECTED_CLOSE", "2027-03-31"));
        expect("The Board authorized the repurchase of up to $1.5 billion of common stock through December 31, 2028.",
                Map.of("MAX_AMOUNT", 1.5e9, "BUYBACK_END", "2028-12-31"));
        expect("announced a new $500 million share repurchase program", Map.of("MAX_AMOUNT", 5e8));
        // Not deal terms.
        expect("The Board declared a dividend of $0.25 per share in cash.", Map.of());
        expect("Common Stock, par value $0.01 per share. Diluted earnings of $3.10 per share.", Map.of());
        expect("The company repurchased shares at an average price of $25 during the quarter.", Map.of());
        expect("The merger is expected to close in the first quarter of fiscal 2027.", Map.of());
        realWordings();
    }

    /** Short phrases quoted from press releases and 8-K filings on sec.gov, 2019 to 2026. */
    private static void realWordings() {
        expect("SIFCO stockholders will receive $32.34 per share in cash. The transaction is expected to close by the end of March 2027",
                Map.of("CASH_PER_SHARE", 32.34, "EXPECTED_CLOSE", "2027-03-31"));
        expect("Commerce shareholders will receive $4.15 per share in cash, representing a premium of approximately 28% to Commerce's "
                        + "closing stock price on December 23, 2026. The transaction is expected to close in the first quarter of 2027",
                Map.of("CASH_PER_SHARE", 4.15, "EXPECTED_CLOSE", "2027-03-31"));
        expect("Eventbrite stockholders will receive $4.50 in cash for each share of Eventbrite capital stock that they own. "
                        + "It is expected to close in the first half of 2026", Map.of("CASH_PER_SHARE", 4.5, "EXPECTED_CLOSE", "2026-06-30"));
        expect("for $6.28 per share in cash at closing plus one non-tradable contingent value right (CVR) per share. "
                        + "The transaction is expected to close at the end of the fourth quarter 2026",
                Map.of("CASH_PER_SHARE", 6.28, "EXPECTED_CLOSE", "2026-12-31"));
        expect("for $3.15 per share through an all-cash tender offer. It is expected to close in the third quarter of 2026",
                Map.of("CASH_PER_SHARE", 3.15, "EXPECTED_CLOSE", "2026-09-30"));
        expect("Premier stockholders will receive $28.25 in cash per share, representing a 23.8% premium to Premier's 60-day "
                        + "volume-weighted average price as of September 5, 2025. The transaction is expected to close by the first quarter "
                        + "of calendar year 2026", Map.of("CASH_PER_SHARE", 28.25, "EXPECTED_CLOSE", "2026-03-31"));
        List<Object> raised = TermExtractor.extract(List.of(new FilingDocument("8-K", "u",
                "from $130.00 per share in cash to $145.00 per share in cash"))).stream().map(TermExtractor.Candidate::value).toList();
        if (!raised.equals(List.of(130.0, 145.0))) {
            throw new AssertionError("both the old and the new price are offered to the reviewer: " + raised);
        }
    }

    private static void expect(String text, Map<String, Object> expected) {
        Map<String, Object> actual = TermExtractor.extract(List.of(new FilingDocument("EX-99.1", "u", text))).stream()
                .collect(Collectors.toMap(item -> item.field().name(), TermExtractor.Candidate::value, (first, second) -> first));
        if (!expected.equals(actual)) {
            throw new AssertionError(text + "\n  expected " + expected + "\n  but was " + actual);
        }
    }
}
