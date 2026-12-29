package com.eventalpha.terms;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds sentences saying that a deal moved on. Merger agreements describe termination and closing at length as
 * possibilities, so only wordings about something that has happened count. A person decides what is published.
 */
final class DealStageExtractor {
    private static final int MAX_PER_STATUS = 2;
    private static final String DEAL = "(?:merger|mergers|acquisition|offer|transactions?|business combination|arrangement)";
    private static final String AGREEMENT =
            "(?:agreement and plan of merger|merger agreement|transaction agreement|business combination agreement|arrangement agreement)";
    /** "if the merger agreement is terminated" and the like. */
    private static final Pattern HYPOTHETICAL = Pattern.compile(
            "\\b(if|unless|until|upon|whether|event that|may|might|could|would|should|will|prior to|failure to)\\b[^.;]{0,60}$",
            Pattern.CASE_INSENSITIVE);

    private record Rule(DealStatus status, Pattern pattern) {
    }

    private static Rule rule(DealStatus status, String regex) {
        return new Rule(status, Pattern.compile(regex, Pattern.CASE_INSENSITIVE));
    }

    private static final List<Rule> RULES = List.of(
            rule(DealStatus.TERMINATED, "\\bterminated (?:the |that certain |its )?(?:previously announced )?" + AGREEMENT),
            rule(DealStatus.TERMINATED, "\\b(?:mutually )?agreed to terminate (?:the |their |its )?(?:previously announced )?" + AGREEMENT),
            rule(DealStatus.TERMINATED, "\\b" + AGREEMENT + " (?:has been|was) terminated"),
            rule(DealStatus.TERMINATED, "\\b(?:delivered|provided|received) (?:a |written )*notice (?:of termination of|terminating) (?:the )?" + AGREEMENT),
            rule(DealStatus.COMPLETED, "\\b(?:completed|consummated) (?:the |its )?(?:previously announced |proposed )?" + DEAL + "\\b"),
            rule(DealStatus.COMPLETED, "\\b" + DEAL + " (?:was completed|was consummated|became effective)"),
            rule(DealStatus.COMPLETED, "\\bthe company became an? (?:direct |indirect |direct and |or )*wholly[- ]owned subsidiary of"),
            rule(DealStatus.CLOSING, "\\b(?:stockholders|shareholders) (?:voted to )?(?:approved?|adopted?) (?:and adopted? )?(?:a |the )?(?:proposal to )?(?:approve |adopt )?(?:and adopt )?(?:the )?" + AGREEMENT),
            rule(DealStatus.CLOSING, "\\bexpiration (?:or (?:early )?termination )?of the waiting period under the (?:hsr|hart)[^.]{0,80}? satisfie[sd]"),
            rule(DealStatus.CLOSING, "\\ball (?:required |necessary )?regulatory approvals[^.]{0,60}? have been (?:received|obtained)"),
            rule(DealStatus.APPROVAL, "\\bspecial meeting of (?:the )?(?:stockholders|shareholders)[^.]{0,200}?\\b(?:proposal to )?(?:adopt|approve) (?:the )?" + AGREEMENT)
    );

    private DealStageExtractor() {
    }

    static List<Map<String, Object>> extract(List<FilingDocument> documents) {
        List<Map<String, Object>> output = new ArrayList<>();
        Map<DealStatus, Integer> counts = new LinkedHashMap<>();
        for (Rule rule : RULES) {
            for (FilingDocument document : documents) {
                // An agreement filed as an exhibit only says what could happen.
                if (document.name().startsWith("EX-2") || document.name().startsWith("EX-10")) {
                    continue;
                }
                Matcher matcher = rule.pattern().matcher(document.text());
                while (matcher.find() && counts.getOrDefault(rule.status(), 0) < MAX_PER_STATUS) {
                    String before = document.text().substring(Math.max(0, matcher.start() - 90), matcher.start());
                    if (HYPOTHETICAL.matcher(before).find()) {
                        continue;
                    }
                    counts.merge(rule.status(), 1, Integer::sum);
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("status", rule.status().name());
                    item.put("quote", TermExtractor.quote(document.text(), matcher));
                    item.put("document", document.name());
                    item.put("url", document.url());
                    item.put("offset", matcher.start());
                    output.add(item);
                }
            }
        }
        return output;
    }
}
