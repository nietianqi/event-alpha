package com.eventalpha.terms;

import com.eventalpha.data.Json;
import com.eventalpha.data.store.Hashes;
import com.eventalpha.model.EventSignal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * All reviewed filings about one takeover, oldest first. A deal is not stored: it is put together from the
 * decision on each filing, so correcting a decision corrects the deal. A company has one open deal at a time;
 * a rival bid belongs to the same deal, because the holder of the shares faces one situation.
 */
public final class Deal {
    /** What one filing changed. */
    public record Step(EventSignal event, Map<String, Object> record, DealStatus status, boolean statusChanged,
                       List<String> labels, List<Change> changes) {
        /** Quote, date and reason that belong to the status. */
        public Map<String, Object> progress() {
            return Json.map(record.getOrDefault("progress", Map.of()));
        }
    }

    public record Change(TermField field, Object from, Object to, Map<String, Object> source) {
    }

    private final String id;
    private final List<Step> steps = new ArrayList<>();
    private final Map<TermField, Map<String, Object>> terms = new EnumMap<>(TermField.class);
    private int raises;
    private int extensions;

    private Deal(String id) {
        this.id = id;
    }

    /** Groups the approved deal filings of one company. */
    static List<Deal> assemble(String companyKey, Map<EventSignal, Map<String, Object>> approved) {
        List<Deal> deals = new ArrayList<>();
        approved.entrySet().stream()
                .sorted(Comparator.comparing((Map.Entry<EventSignal, Map<String, Object>> item) -> item.getKey().publishedAt())
                        .thenComparing(item -> String.valueOf(item.getValue().get("reviewedAt"))))
                .forEach(item -> {
                    Deal last = deals.isEmpty() ? null : deals.get(deals.size() - 1);
                    if (last == null || last.status().ended() && hasOffer(fields(item.getValue()))) {
                        last = new Deal("deal_" + Hashes.sha256(companyKey).substring(0, 12) + "_" + (deals.size() + 1));
                        deals.add(last);
                    }
                    last.add(item.getKey(), item.getValue());
                });
        return deals;
    }

    static Map<TermField, Map<String, Object>> fields(Map<String, Object> record) {
        Map<TermField, Map<String, Object>> output = new EnumMap<>(TermField.class);
        Json.maps(record.get("fields")).forEach(item -> output.put(TermField.fromCode(Json.text(item.get("field"), "")), item));
        return output;
    }

    static boolean hasOffer(Map<TermField, Map<String, Object>> fields) {
        return fields.containsKey(TermField.CASH_PER_SHARE) || fields.containsKey(TermField.EXCHANGE_RATIO);
    }

    private void add(EventSignal event, Map<String, Object> record) {
        boolean first = steps.isEmpty();
        Map<String, Object> progress = Json.map(record.getOrDefault("progress", Map.of()));
        List<Change> changes = new ArrayList<>();
        for (String code : Json.strings(progress.get("removed"))) {
            TermField field = TermField.fromCode(code);
            Map<String, Object> old = terms.remove(field);
            if (old != null) {
                changes.add(new Change(field, old.get("value"), null, null));
            }
        }
        fields(record).forEach((field, item) -> {
            Map<String, Object> old = terms.put(field, item);
            if (!first && (old == null || !same(old.get("value"), item.get("value")))) {
                changes.add(new Change(field, old == null ? null : old.get("value"), item.get("value"), item));
            }
        });
        String declared = Json.text(progress.get("status"));
        DealStatus before = first ? null : status();
        DealStatus after = declared == null ? Objects.requireNonNullElse(before, DealStatus.ANNOUNCED) : DealStatus.fromCode(declared);
        steps.add(new Step(event, record, after, after != before, labels(before, after, changes, progress), changes));
    }

    private List<String> labels(DealStatus before, DealStatus after, List<Change> changes, Map<String, Object> progress) {
        List<String> labels = new ArrayList<>();
        if (after != before) {
            labels.add(after.label());
        }
        if (Json.bool(progress.get("competing"), false)) {
            labels.add("出现竞价");
        }
        List<Change> offer = changes.stream()
                .filter(item -> item.field() == TermField.CASH_PER_SHARE || item.field() == TermField.EXCHANGE_RATIO).toList();
        if (!offer.isEmpty()) {
            // Cash against shares cannot be compared without prices.
            boolean comparable = offer.stream().allMatch(item -> item.from() != null && item.to() != null);
            if (comparable && offer.stream().allMatch(item -> compare(item) > 0)) {
                raises++;
                labels.add("提高报价");
            } else {
                labels.add(comparable && offer.stream().allMatch(item -> compare(item) < 0) ? "降低报价" : "对价变化");
            }
        }
        List<Change> dates = changes.stream().filter(item -> "date".equals(item.field().type()) && item.from() != null
                && item.to() != null).toList();
        if (dates.stream().anyMatch(item -> compare(item) > 0)) {
            extensions++;
            labels.add("延期");
        } else if (!dates.isEmpty()) {
            labels.add("日期提前");
        }
        if (labels.isEmpty()) {
            labels.add(changes.isEmpty() ? "状态不变" : "补充条款");
        }
        return labels;
    }

    private static int compare(Change change) {
        return change.from() instanceof Number from && change.to() instanceof Number to
                ? Double.compare(to.doubleValue(), from.doubleValue())
                : String.valueOf(change.to()).compareTo(String.valueOf(change.from()));
    }

    private static boolean same(Object left, Object right) {
        return left instanceof Number one && right instanceof Number two
                ? one.doubleValue() == two.doubleValue() : Objects.equals(left, right);
    }

    public String id() {
        return id;
    }

    public List<Step> steps() {
        return List.copyOf(steps);
    }

    public Step first() {
        return steps.get(0);
    }

    public Step latest() {
        return steps.get(steps.size() - 1);
    }

    public DealStatus status() {
        return latest().status();
    }

    /** The terms in force: each field comes from the last filing that changed it. */
    public Map<TermField, Map<String, Object>> terms() {
        return new EnumMap<>(terms);
    }

    public int raises() {
        return raises;
    }

    public int extensions() {
        return extensions;
    }

    boolean contains(EventSignal event) {
        return steps.stream().anyMatch(step -> step.event().id().equals(event.id()));
    }

    /** A running tender offer ends on its expiry date, everything else on the expected closing date. */
    public LocalDate endDate() {
        Map<String, Object> item = terms.getOrDefault(TermField.TENDER_EXPIRY, terms.get(TermField.EXPECTED_CLOSE));
        return item == null ? null : LocalDate.parse(String.valueOf(item.get("value")));
    }

    /** The step that ended the deal, or null while it is open. */
    public Step end() {
        return status().ended()
                ? steps.stream().filter(step -> step.status().ended() && step.progress().get("effectiveDate") != null)
                        .reduce((one, two) -> two).orElse(latest())
                : null;
    }
}
