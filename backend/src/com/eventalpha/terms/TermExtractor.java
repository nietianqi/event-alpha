package com.eventalpha.terms;

import java.time.LocalDate;
import java.time.Month;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds candidate terms in English filings. Each candidate keeps the sentence around it and its position,
 * because a person decides which candidates are published.
 */
final class TermExtractor {
    static final String VERSION = "terms-2026.12.28.2";
    private static final int MAX_CANDIDATES_PER_FIELD = 4;
    private static final int QUOTE_BEFORE = 140;
    private static final int QUOTE_AFTER = 120;

    private static final String MONEY = "\\$ ?(\\d{1,3}(?:,\\d{3})+(?:\\.\\d+)?|\\d+(?:\\.\\d+)?)";
    private static final String MONTHS =
            "January|February|March|April|May|June|July|August|September|October|November|December";
    private static final String DATE = "(" + MONTHS + ") (\\d{1,2}), (20\\d{2})";
    /** Per-share amounts that are not deal consideration. */
    private static final Pattern NOT_CONSIDERATION = Pattern.compile(
            "dividend|distribution|par value|exercise price|conversion price|strike|earnings|net income|warrant",
            Pattern.CASE_INSENSITIVE);

    record Candidate(TermField field, Object value, String quote, String document, String url, int offset) {
        Map<String, Object> toMap() {
            Map<String, Object> output = new LinkedHashMap<>();
            output.put("field", field.name());
            output.put("value", value);
            output.put("quote", quote);
            output.put("document", document);
            output.put("url", url);
            output.put("offset", offset);
            return output;
        }
    }

    private record Rule(TermField field, Pattern pattern, Function<MatchResult, Object> value, boolean consideration) {
    }

    private static Rule rule(TermField field, String regex, Function<MatchResult, Object> value) {
        return new Rule(field, Pattern.compile(regex, Pattern.CASE_INSENSITIVE), value, field == TermField.CASH_PER_SHARE);
    }

    private static final List<Rule> RULES = List.of(
            rule(TermField.CASH_PER_SHARE, MONEY + " (?:per share,? )?(?:net )?(?:to the (?:seller|holder)s?,? )?(?:thereof )?in cash", TermExtractor::number),
            rule(TermField.CASH_PER_SHARE, MONEY + " in cash,? (?:per|for each) share", TermExtractor::number),
            rule(TermField.CASH_PER_SHARE, "(?:offer|purchase|merger|cash) (?:price|consideration) of " + MONEY + " per share", TermExtractor::number),
            rule(TermField.CASH_PER_SHARE, MONEY + " per share,? (?:through|in|via|pursuant to|by way of) an all[- ]cash", TermExtractor::number),
            rule(TermField.EXCHANGE_RATIO, "exchange ratio (?:of|equal to|is|will be) (\\d+\\.\\d+)", TermExtractor::number),
            rule(TermField.EXCHANGE_RATIO, "(\\d+\\.\\d{2,}) (?:of a share|shares?|of one share) of (?:[^.]|\\.\\d){0,80}?(?:common stock|ordinary shares?|class a)(?:[^.]|\\.\\d){0,60}? (?:for each|per) ", TermExtractor::number),
            rule(TermField.UNAFFECTED_PRICE, "closing (?:share |stock |sale |trading )?price (?:per share )?(?:of [^$.]{0,60})?(?:of |was )" + MONEY + " (?:per share )?on ", TermExtractor::number),
            rule(TermField.TENDER_EXPIRY, "(?:offer|withdrawal rights)(?:[^.]|\\.\\d){0,120}?expires? (?:at|on|as of|one minute)[^$]{0,110}?" + DATE, match -> date(match, 1)),
            rule(TermField.EXPECTED_CLOSE, "(?:expect|anticipat)(?:[^.]|\\.\\d){0,100}?(?:clos|complet|consummat)(?:[^.]|\\.\\d){0,60}? (first|second|third|fourth) (calendar )?(quarter|half)(?: of)? (?:calendar (?:year )?)?(20\\d{2})", TermExtractor::periodEnd),
            rule(TermField.EXPECTED_CLOSE, "(?:expect|anticipat)(?:[^.]|\\.\\d){0,100}?(?:clos|complet|consummat)(?:[^.]|\\.\\d){0,40}? (?:in|by|during|on or about|around) (?:the end of )?(" + MONTHS + ") (?:(\\d{1,2}), )?(20\\d{2})", TermExtractor::monthEnd),
            rule(TermField.EXPECTED_CLOSE, "(?:expect|anticipat)(?:[^.]|\\.\\d){0,100}?(?:clos|complet|consummat)(?:[^.]|\\.\\d){0,40}? by (?:the )?(?:end of|year-?end) (?:calendar )?(?:year )?(20\\d{2})", match -> LocalDate.of(Integer.parseInt(match.group(1)), 12, 31).toString()),
            rule(TermField.OUTSIDE_DATE, "(?:outside|end|termination) date(?:[^.]|\\.\\d){0,120}?" + DATE, match -> date(match, 1)),
            rule(TermField.MAX_AMOUNT, "(?:repurchase|buy ?back)[^.$]{0,160}?(?:up to|of)[^.$]{0,40}?" + MONEY + " (million|billion)?", TermExtractor::amount),
            rule(TermField.MAX_AMOUNT, MONEY + " (million|billion) (?:share|stock) (?:repurchase|buy ?back)", TermExtractor::amount),
            rule(TermField.MAX_SHARES, "(?:repurchase|buy ?back)[^.$]{0,80}?up to (?:an aggregate of )?(\\d{1,3}(?:,\\d{3})+) (?:of its |of the company's )?(?:outstanding )?(?:shares|common)", TermExtractor::number),
            rule(TermField.BUYBACK_END, "(?:repurchase|buy ?back)(?:[^.]|\\.\\d){0,160}?(?:expires?|terminates?|through|until|ending)(?:[^.]|\\.\\d){0,30}?" + DATE, match -> date(match, 1))
    );

    private TermExtractor() {
    }

    static List<Candidate> extract(List<FilingDocument> documents) {
        Map<String, Candidate> found = new LinkedHashMap<>();
        Map<TermField, Integer> counts = new LinkedHashMap<>();
        for (Rule rule : RULES) {
            for (FilingDocument document : documents) {
                Matcher matcher = rule.pattern().matcher(document.text());
                while (matcher.find() && counts.getOrDefault(rule.field(), 0) < MAX_CANDIDATES_PER_FIELD) {
                    String before = document.text().substring(Math.max(0, matcher.start() - 60), matcher.start());
                    if (rule.consideration() && NOT_CONSIDERATION.matcher(before + matcher.group()).find()) {
                        continue;
                    }
                    Object value = rule.value().apply(matcher.toMatchResult());
                    String key = rule.field() + "|" + value;
                    if (value != null && !found.containsKey(key)) {
                        found.put(key, new Candidate(rule.field(), value, quote(document.text(), matcher), document.name(),
                                document.url(), matcher.start()));
                        counts.merge(rule.field(), 1, Integer::sum);
                    }
                }
            }
        }
        return new ArrayList<>(found.values());
    }

    static String quote(String text, Matcher matcher) {
        int start = Math.max(0, matcher.start() - QUOTE_BEFORE);
        int end = Math.min(text.length(), matcher.end() + QUOTE_AFTER);
        while (start > 0 && start < matcher.start() && text.charAt(start - 1) != ' ') {
            start++;
        }
        while (end < text.length() && end > matcher.end() && text.charAt(end) != ' ') {
            end--;
        }
        return text.substring(start, end).trim();
    }

    private static Object number(MatchResult match) {
        double value = Double.parseDouble(match.group(1).replace(",", ""));
        return value > 0 ? value : null;
    }

    private static Object amount(MatchResult match) {
        String unit = match.group(2);
        double value = Double.parseDouble(match.group(1).replace(",", ""));
        if (unit == null) {
            // "$25 per share" next to a buyback is a price, not the size of the programme.
            return value >= 100_000 ? value : null;
        }
        return Math.rint(value * (unit.equalsIgnoreCase("billion") ? 1e9 : 1e6));
    }

    private static Object date(MatchResult match, int group) {
        return day(match.group(group), match.group(group + 1), match.group(group + 2));
    }

    private static Object day(String month, String day, String year) {
        YearMonth yearMonth = YearMonth.of(Integer.parseInt(year), Month.valueOf(month.toUpperCase(Locale.ROOT)));
        int number = Integer.parseInt(day);
        return yearMonth.isValidDay(number) ? yearMonth.atDay(number).toString() : null;
    }

    /** A quarter or half is stored as its last day, the conservative choice for an annualised return. */
    private static Object periodEnd(MatchResult match) {
        int index = List.of("first", "second", "third", "fourth").indexOf(match.group(1).toLowerCase(Locale.ROOT)) + 1;
        int monthsPerPeriod = match.group(3).equalsIgnoreCase("half") ? 6 : 3;
        int month = index * monthsPerPeriod;
        return month > 12 ? null : YearMonth.of(Integer.parseInt(match.group(4)), month).atEndOfMonth().toString();
    }

    private static Object monthEnd(MatchResult match) {
        if (match.group(2) != null) {
            return day(match.group(1), match.group(2), match.group(3));
        }
        return YearMonth.of(Integer.parseInt(match.group(3)), Month.valueOf(match.group(1).toUpperCase(Locale.ROOT)))
                .atEndOfMonth().toString();
    }
}
