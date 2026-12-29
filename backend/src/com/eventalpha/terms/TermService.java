package com.eventalpha.terms;

import com.eventalpha.api.ConflictException;
import com.eventalpha.config.AppConfig;
import com.eventalpha.data.Json;
import com.eventalpha.data.source.SourceHttp;
import com.eventalpha.data.store.Hashes;
import com.eventalpha.data.store.JsonRecordStore;
import com.eventalpha.model.EventCategory;
import com.eventalpha.model.EventSignal;
import com.eventalpha.model.Rating;
import java.io.IOException;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Reads recent SEC filings, proposes terms, and holds them until a reviewer approves. Only approved terms
 * leave this class through {@link #published}. TDnet and CNINFO publish PDF files, which are not parsed:
 * reviewers enter those terms by hand with a quote from the original.
 */
public final class TermService {
    private static final Duration FETCH_WINDOW = Duration.ofDays(7);
    private static final Duration QUEUE_WINDOW = Duration.ofDays(30);
    private static final int MAX_ATTEMPTS = 5;
    private static final int MAX_FILING_BYTES = 12 * 1024 * 1024;
    /** 8-K items whose text or exhibits announce deals and buybacks, or say how a deal goes on. */
    private static final Set<String> TERM_ITEMS = Set.of("1.01", "1.02", "2.01", "2.02", "3.01", "5.01", "5.07", "7.01",
            "8.01");
    /** Words without which a filing cannot change or end a deal. */
    private static final Pattern DEAL_WORDS = Pattern.compile("\\b(merger|tender offer|business combination"
            + "|(?:acquisition|arrangement|transaction) agreement|scheme of arrangement|offer to (?:purchase|acquire)"
            + "|take-?over|going[- ]private|take[- ]private|to be acquired)\\b", Pattern.CASE_INSENSITIVE);

    private final JsonRecordStore records;
    private final AtomicLong decisions = new AtomicLong();
    private final Supplier<List<EventSignal>> events;
    private final Clock clock;
    private final SourceHttp http = new SourceHttp(500);
    private final String userAgent;

    public TermService(AppConfig config, Supplier<List<EventSignal>> events, Clock clock) {
        this.records = new JsonRecordStore(config.storageDir().resolve("terms.db.json"), "eventId");
        this.events = events;
        this.clock = clock;
        this.userAgent = "EventAlpha " + config.get("EVENT_ALPHA_SEC_CONTACT", "/1.0");
    }

    // --- Extraction ---------------------------------------------------------------------------------------

    /** Reads up to {@code limit} filings that have not been read yet. */
    public void extractPending(int limit) throws InterruptedException {
        Instant now = clock.instant();
        Map<String, Map<String, Object>> known = recordsById();
        List<EventSignal> due = events.get().stream()
                .filter(TermService::readable)
                .filter(event -> event.publishedAt().isAfter(now.minus(FETCH_WINDOW)))
                .filter(event -> isDue(known.get(event.id()), event, now))
                .sorted(Comparator.comparing(EventSignal::publishedAt).reversed())
                .limit(limit)
                .toList();
        for (EventSignal event : due) {
            extract(event, now);
        }
    }

    private static boolean readable(EventSignal event) {
        if (!"sec".equals(event.raw().collector()) || !event.raw().sourceUrl().endsWith("-index.htm")) {
            return false;
        }
        // 425 and S-4 repeat what the merger agreement says, so they only count as later filings of a deal.
        if (event.raw().formType().startsWith("425") || event.raw().formType().startsWith("S-4")) {
            return false;
        }
        return event.raw().formType().startsWith("8-K")
                ? event.raw().itemCodes().stream().anyMatch(TERM_ITEMS::contains)
                : event.category() == EventCategory.M_AND_A || event.category() == EventCategory.BUYBACK;
    }

    /** A revised filing is read again, because the proposals of the old version no longer count. */
    private static boolean isDue(Map<String, Object> record, EventSignal event, Instant now) {
        if (record == null || !event.contentHash().equals(record.get("attemptedHash"))) {
            return true;
        }
        Instant nextAttempt = Json.instant(record.get("nextAttemptAt"));
        return nextAttempt != null && !nextAttempt.isAfter(now) && Json.integer(record.get("attempts"), 0) < MAX_ATTEMPTS;
    }

    private void extract(EventSignal event, Instant now) throws InterruptedException {
        List<TermExtractor.Candidate> candidates = null;
        List<Map<String, Object>> stages = List.of();
        Boolean mentionsDeal = null;
        String error = null;
        try {
            String indexUrl = event.raw().sourceUrl();
            String submissionUrl = indexUrl.substring(0, indexUrl.length() - "-index.htm".length()) + ".txt";
            String folder = indexUrl.substring(0, indexUrl.lastIndexOf('/') + 1);
            List<FilingDocument> documents =
                    FilingDocument.parseSubmission(http.getUpTo(submissionUrl, userAgent, MAX_FILING_BYTES), folder);
            candidates = TermExtractor.extract(documents);
            stages = DealStageExtractor.extract(documents);
            // Without readable text it stays unknown, which counts as possible.
            mentionsDeal = documents.isEmpty() ? null
                    : documents.stream().anyMatch(document -> DEAL_WORDS.matcher(document.text()).find());
        } catch (IOException exception) {
            error = exception.getMessage() == null ? "网络连接失败" : exception.getMessage();
        }
        saveExtraction(event, now, candidates, stages, mentionsDeal, error);
    }

    /**
     * Reading a filing takes seconds, and a reviewer can decide in the meantime. The record is therefore read
     * again under the lock, and a decision made by a person is never touched.
     */
    private synchronized void saveExtraction(EventSignal event, Instant now, List<TermExtractor.Candidate> candidates,
                                             List<Map<String, Object>> stages, Boolean mentionsDeal, String error) {
        Map<String, Object> record = record(event.id()).orElseGet(LinkedHashMap::new);
        boolean retry = event.contentHash().equals(record.get("attemptedHash"));
        int attempts = retry ? Json.integer(record.get("attempts"), 0) + 1 : 1;
        record.put("eventId", event.id());
        record.put("attempts", attempts);
        record.put("attemptedHash", event.contentHash());
        record.put("extractorVersion", TermExtractor.VERSION);
        record.put("checkedAt", now.toString());
        record.put("mentionsDeal", mentionsDeal);
        record.put("error", error);
        record.put("nextAttemptAt", error == null ? null : now.plus(Duration.ofMinutes(5L << attempts)).toString());
        String status = "failed";
        if (candidates != null) {
            record.put("stages", stages);
            record.put("candidates", candidates.stream().map(TermExtractor.Candidate::toMap).toList());
            status = candidates.stream().anyMatch(TermService::isSubstantial) ? "pending" : "none";
        } else if (!retry) {
            record.put("candidates", List.of());
            record.put("stages", List.of());
        }
        if (!reviewed(Json.text(record.get("status"), ""))) {
            record.put("status", status);
        }
        records.put(record);
    }

    /** A date or an old price alone does not make a deal or a buyback. */
    private static boolean isSubstantial(TermExtractor.Candidate candidate) {
        return EnumSet.of(TermField.CASH_PER_SHARE, TermField.EXCHANGE_RATIO, TermField.MAX_AMOUNT, TermField.MAX_SHARES)
                .contains(candidate.field());
    }

    // --- Review -------------------------------------------------------------------------------------------

    /** Extracted filings waiting for a decision, plus important deals and buybacks that need manual entry. */
    public List<Map<String, Object>> queue() {
        Instant oldest = clock.instant().minus(QUEUE_WINDOW);
        Context context = context();
        List<Map<String, Object>> output = new ArrayList<>();
        context.events().stream()
                .sorted(Comparator.comparing(EventSignal::publishedAt).reversed())
                .forEach(event -> {
                    Map<String, Object> record = context.records().getOrDefault(event.id(), Map.of());
                    String reason = reason(event, record, context);
                    boolean recent = event.publishedAt().isAfter(oldest);
                    if (reason != null && (recent || "changed".equals(reason) || "overdue".equals(reason))) {
                        output.add(item(event, record, reason, context));
                    }
                });
        return output;
    }

    /** Any filing, so that a reviewer can record what a later filing says or correct an earlier decision. */
    public Map<String, Object> reviewItem(EventSignal event) {
        Context context = context();
        Map<String, Object> record = context.records().getOrDefault(event.id(), Map.of());
        String reason = reason(event, record, context);
        return item(event, record, reason == null ? "opened" : reason, context);
    }

    /** Why a filing needs a decision now, or null when it does not. */
    private String reason(EventSignal event, Map<String, Object> record, Context context) {
        String status = Json.text(record.get("status"), "");
        if (reviewed(status)) {
            // Approved terms of an older deal still have to be checked when the filing changes.
            Hold hold = hold(event, record, context);
            if (hold == Hold.REVISED) {
                // When another filing of the deal was revised, that one is in the queue instead.
                boolean own = !event.contentHash().equals(record.get("contentHash"));
                return own || !dealOf(event, context).map(deal -> Deal.hasOffer(deal.terms())).orElse(true) ? "changed" : null;
            }
            return hold == Hold.UNCONFIRMED ? "changed" : hold == Hold.OVERDUE ? "overdue" : null;
        }
        if ("pending".equals(status)) {
            return "extracted";
        }
        boolean manual = (event.category() == EventCategory.M_AND_A || event.category() == EventCategory.BUYBACK)
                && event.scoreBreakdown().total() >= Rating.DEFAULT_ALERT_THRESHOLD;
        return manual ? "manual" : null;
    }

    private Map<String, Object> item(EventSignal event, Map<String, Object> record, String reason, Context context) {
        Deal deal = dealBefore(event, context);
        List<EventSignal> followUps = followUps(event, context);
        Set<String> confirmed = confirmed(event, record, context);
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("event", event.toMap());
        item.put("reviewToken", reviewToken(event, record, followUps, deal));
        item.put("reason", reason);
        item.put("followUps", followUps.stream().sorted(Comparator.comparing(EventSignal::publishedAt).reversed())
                .map(later -> Map.of("eventId", later.id(), "title", later.title(), "label", later.classification().label(),
                        "publishedAt", later.publishedAt().toString(), "sourceUrl", later.raw().sourceUrl(),
                        "confirmed", confirmed.contains(versionKey(later)))).toList());
        item.put("candidates", record.getOrDefault("candidates", List.of()));
        item.put("stages", record.getOrDefault("stages", List.of()));
        boolean approved = "approved".equals(record.get("status"));
        item.put("current", approved ? record.getOrDefault("fields", List.of()) : List.of());
        item.put("progress", approved ? record.get("progress") : null);
        item.put("canConfirm", approved && hold(event, record, context) == Hold.UNCONFIRMED);
        item.put("deal", deal == null ? null : Map.of("status", deal.status().name(), "statusLabel", deal.status().label(),
                "companyName", deal.first().event().companyName(), "startedAt", deal.first().event().publishedAt().toString(),
                "fields", List.copyOf(deal.terms().values())));
        item.put("suggestedKind", approved ? record.get("kind") : deal != null ? TermKind.DEAL.name() : suggestKind(event, record).name());
        return item;
    }

    /** Names exactly what the reviewer was looking at: this version, the other filings and all decisions so far. */
    private static String reviewToken(EventSignal event, Map<String, Object> record, List<EventSignal> followUps, Deal deal) {
        String decisions = deal == null ? "" : deal.steps().stream()
                .map(step -> step.event().id() + ":" + step.record().get("reviewedAt")).collect(Collectors.joining(","));
        return Hashes.sha256(String.join("|", event.id(), String.valueOf(event.version()), event.contentHash(),
                String.join(",", keys(followUps)), String.valueOf(record.get("reviewedAt")), decisions));
    }

    private static List<String> keys(List<EventSignal> events) {
        return events.stream().map(TermService::versionKey).sorted().toList();
    }

    private static String versionKey(EventSignal event) {
        return event.id() + ":" + event.contentHash();
    }

    private void requireCurrent(EventSignal event, Map<String, Object> input) {
        Context context = context();
        String expected = reviewToken(event, record(event.id()).orElse(Map.of()), followUps(event, context),
                dealBefore(event, context));
        if (!expected.equals(input.get("reviewToken"))) {
            throw new ConflictException("公告或复核结果在你打开页面后有变化，请核对最新内容后重新提交");
        }
    }

    private static boolean reviewed(String status) {
        return "approved".equals(status) || "rejected".equals(status);
    }

    private static TermKind suggestKind(EventSignal event, Map<String, Object> record) {
        List<String> fields = Json.maps(record.get("candidates")).stream().map(item -> Json.text(item.get("field"), "")).toList();
        boolean deal = fields.contains("CASH_PER_SHARE") || fields.contains("EXCHANGE_RATIO");
        boolean buyback = fields.contains("MAX_AMOUNT") || fields.contains("MAX_SHARES");
        return deal || !buyback && event.category() != EventCategory.BUYBACK ? TermKind.DEAL : TermKind.BUYBACK;
    }

    /**
     * Approves the submitted fields. Every value needs a quote so that a reader can check it. A later filing of
     * an open deal only has to name what it changes.
     */
    public synchronized void approve(String reviewerId, EventSignal event, Map<String, Object> input) {
        requireCurrent(event, input);
        TermKind kind = TermKind.fromCode(Json.text(input.get("kind")));
        Map<TermField, Map<String, Object>> fields = new LinkedHashMap<>();
        for (Map<String, Object> item : Json.maps(input.get("fields"))) {
            TermField field = TermField.fromCode(Json.text(item.get("field"), ""));
            if (field.kind() != kind) {
                throw new IllegalArgumentException(field.label() + "不属于" + kind.label());
            }
            String quote = quote(item.get("quote"), field.label());
            Map<String, Object> clean = new LinkedHashMap<>();
            clean.put("field", field.name());
            clean.put("label", field.label());
            clean.put("type", field.type());
            clean.put("value", field.parse(item.get("value")));
            clean.put("quote", quote);
            clean.put("document", Json.text(item.get("document"), "原文"));
            clean.put("url", trustedUrl(event, Json.text(item.get("url"))));
            clean.put("offset", item.get("offset") instanceof Number number ? number.intValue() : null);
            if (fields.put(field, clean) != null) {
                throw new IllegalArgumentException(field.label() + "只能选一个值");
            }
        }
        Map<String, Object> progress = null;
        if (kind == TermKind.DEAL) {
            Deal deal = dealBefore(event, context());
            progress = progress(event, input, deal);
            Map<TermField, Map<String, Object>> merged = new HashMap<>(deal == null ? Map.of() : deal.terms());
            Json.strings(progress.get("removed")).forEach(code -> merged.remove(TermField.fromCode(code)));
            merged.putAll(fields);
            if (!Deal.hasOffer(merged)) {
                throw new IllegalArgumentException("并购条款需要现金对价或换股比例");
            }
            boolean unchanged = progress.get("status") == null && !Json.bool(progress.get("competing"), false)
                    && Json.strings(progress.get("removed")).isEmpty();
            if (fields.isEmpty() && unchanged) {
                throw new IllegalArgumentException("请填写这份公告改变了什么；如果没有改变，请选择“没有改变这笔交易”");
            }
        } else if (fields.isEmpty()) {
            throw new IllegalArgumentException("至少需要一项条款；如果没有条款，请选择“没有可发布的条款”");
        }
        decide(reviewerId, event, "approved", kind, List.copyOf(fields.values()), progress);
    }

    /** For a later filing of an open deal this means that it does not change the deal. */
    public synchronized void reject(String reviewerId, EventSignal event, Map<String, Object> input) {
        requireCurrent(event, input);
        decide(reviewerId, event, "rejected", null, List.of(), null);
    }

    /** Keeps the decision as it is and records that the later filings do not change the deal. */
    public synchronized void confirm(String reviewerId, EventSignal event, Map<String, Object> input) {
        requireCurrent(event, input);
        Map<String, Object> record = record(event.id()).orElse(Map.of());
        if (!"approved".equals(record.get("status")) || !event.contentHash().equals(record.get("contentHash"))) {
            throw new IllegalArgumentException("这份公告需要重新核对条款，不能直接确认");
        }
        decide(reviewerId, event, "approved", TermKind.fromCode(Json.text(record.get("kind"))),
                Json.maps(record.get("fields")), record.get("progress") == null ? null : Json.map(record.get("progress")));
    }

    private static String quote(Object value, String label) {
        String quote = Json.text(value);
        if (quote == null || quote.length() > 1000) {
            throw new IllegalArgumentException(label + "缺少原文摘录，或摘录超过 1000 字");
        }
        return quote;
    }

    /** Status, rival bid and dropped terms as reported by this filing. */
    private Map<String, Object> progress(EventSignal event, Map<String, Object> input, Deal deal) {
        Map<String, Object> raw = Json.map(input.get("progress") == null ? Map.of() : input.get("progress"));
        String code = Json.text(raw.get("status"));
        DealStatus status = code == null ? null : DealStatus.fromCode(code);
        boolean competing = Json.bool(raw.get("competing"), false);
        List<String> removed = Json.strings(raw.get("removed"));
        for (String field : removed) {
            if (deal == null || !deal.terms().containsKey(TermField.fromCode(field))) {
                throw new IllegalArgumentException(TermField.fromCode(field).label() + "不在这笔交易的现有条款里");
            }
        }
        Map<String, Object> output = new LinkedHashMap<>();
        output.put("status", status == null ? null : status.name());
        output.put("competing", competing);
        output.put("removed", removed);
        // A deal starts as announced, which its terms already prove.
        if (competing || !removed.isEmpty() || status != null && !(deal == null && status == DealStatus.ANNOUNCED)) {
            output.put("quote", quote(raw.get("quote"), "交易状态"));
            output.put("document", Json.text(raw.get("document"), "原文"));
            output.put("url", trustedUrl(event, Json.text(raw.get("url"))));
            output.put("offset", raw.get("offset") instanceof Number number ? number.intValue() : null);
        }
        if (status != null && status.ended()) {
            LocalDate date;
            try {
                date = LocalDate.parse(Json.text(raw.get("effectiveDate"), ""));
            } catch (DateTimeException exception) {
                throw new IllegalArgumentException("请填写完成或终止的日期，格式为 2027-01-31");
            }
            ZoneId zone = event.market().zone();
            LocalDate started = LocalDate.ofInstant((deal == null ? event : deal.first().event()).publishedAt(), zone);
            if (date.isAfter(LocalDate.now(clock.withZone(zone))) || deal != null && date.isBefore(started)) {
                throw new IllegalArgumentException("完成或终止的日期不能晚于今天，也不能早于交易宣布日 " + started);
            }
            output.put("effectiveDate", date.toString());
            if (status == DealStatus.TERMINATED) {
                output.put("reason", DealEndReason.fromCode(Json.text(raw.get("reason"))).name());
            }
        }
        return output;
    }

    /** Links are shown to customers, so they may only lead into the filing itself. */
    private static String trustedUrl(EventSignal event, String url) {
        String source = event.raw().sourceUrl();
        String folder = source.substring(0, source.lastIndexOf('/') + 1);
        return url != null && url.startsWith(folder) ? url : source;
    }

    private void decide(String reviewerId, EventSignal event, String status, TermKind kind, List<Map<String, Object>> fields,
                        Map<String, Object> progress) {
        Map<String, Object> record = record(event.id()).orElseGet(LinkedHashMap::new);
        String now = clock.instant().toString();
        List<Map<String, Object>> before = new ArrayList<>(Json.maps(record.get("fields")));
        before.add(Json.map(record.get("progress")));
        List<Map<String, Object>> dated = fields.stream().map(item -> dated(item, before, now)).toList();
        Map<String, Object> datedProgress = progress == null ? null : dated(progress, before, now);
        List<Map<String, Object>> revisions = Json.maps(record.get("revisions"));
        if (record.get("reviewedAt") != null) {
            Map<String, Object> previous = new LinkedHashMap<>();
            for (String name : List.of("status", "kind", "fields", "reviewerId", "reviewedAt", "contentHash", "eventVersion",
                    "confirmed", "progress")) {
                previous.put(name, record.get(name));
            }
            revisions.add(previous);
        }
        record.put("eventId", event.id());
        record.put("status", status);
        record.put("kind", kind == null ? null : kind.name());
        record.put("fields", dated);
        record.put("progress", datedProgress);
        record.put("reviewerId", reviewerId);
        record.put("reviewedAt", now);
        record.put("contentHash", event.contentHash());
        record.put("eventVersion", event.version());
        record.put("confirmed", keys(followUps(event, context())));
        record.put("revisions", revisions);
        records.put(record);
        decisions.incrementAndGet();
    }

    /**
     * Free readers get reviewed content some time after its first approval, so each item keeps that time when it
     * is confirmed or submitted again without a change.
     */
    private static Map<String, Object> dated(Map<String, Object> item, List<Map<String, Object>> before, String now) {
        Map<String, Object> output = new LinkedHashMap<>(item);
        output.remove("approvedAt");
        String since = before.stream().filter(old -> old.get("approvedAt") != null)
                .filter(old -> List.of("field", "value", "quote", "status", "effectiveDate", "reason", "competing", "removed").stream()
                        .allMatch(name -> String.valueOf(old.get(name)).equals(String.valueOf(output.get(name)))))
                .map(old -> String.valueOf(old.get("approvedAt"))).findFirst().orElse(now);
        output.put("approvedAt", since);
        return output;
    }

    /** Grows with every decision, so that work based on the decisions can be kept until the next one. */
    public long decisionCount() {
        return decisions.get();
    }

    private Map<String, Map<String, Object>> recordsById() {
        Map<String, Map<String, Object>> output = new HashMap<>();
        records.list(record -> true).forEach(record -> output.put(String.valueOf(record.get("eventId")), record));
        return output;
    }

    private Optional<Map<String, Object>> record(String eventId) {
        return records.find(item -> eventId.equals(item.get("eventId")));
    }

    // --- Later filings ------------------------------------------------------------------------------------

    /** Why approved terms may not be used in calculations at the moment. */
    public enum Hold {
        REVISED("公告在复核后有修订，条款正在重新核对，价差暂停计算。请以原文为准。"),
        UNCONFIRMED("公司之后又发布了可能影响这笔交易的公告，确认条款没有变化之前，价差暂停计算。请以最新公告为准。"),
        SUPERSEDED("这家公司有更新的已复核条款，价差请看最新的那条公告。"),
        OVERDUE("预计结束日已过，还没有核对到结果公告，状态为“待确认结果”，价差暂停计算。"),
        ENDED("这笔交易已经结束，不再计算价差。");

        private final String message;

        Hold(String message) {
            this.message = message;
        }

        public String message() {
            return message;
        }

        /** The terms are certain, only the spread no longer applies. */
        public boolean termsReadable() {
            return this == SUPERSEDED || this == OVERDUE || this == ENDED;
        }
    }

    private record Context(List<EventSignal> events, Map<String, Map<String, Object>> records,
                           Map<String, List<EventSignal>> byCompany, Map<String, List<Deal>> deals) {
        private Stream<EventSignal> after(EventSignal event) {
            return byCompany.get(companyKey(event)).stream().filter(item -> item.publishedAt().isAfter(event.publishedAt()));
        }
    }

    private Context context() {
        return context(Instant.MAX);
    }

    /** With a {@code newest} time, decisions on later filings are left out, for plans with a delay. */
    private Context context(Instant newest) {
        List<EventSignal> all = events.get();
        Map<String, Map<String, Object>> known = recordsById();
        Map<String, List<EventSignal>> byCompany = all.stream().collect(Collectors.groupingBy(TermService::companyKey));
        Map<String, List<Deal>> deals = new HashMap<>();
        all.stream().filter(event -> isDeal(known.get(event.id())) && !event.publishedAt().isAfter(newest))
                .map(TermService::companyKey).distinct()
                .forEach(key -> deals.put(key, Deal.assemble(key, decided(byCompany.get(key), known, newest))));
        return new Context(all, known, byCompany, deals);
    }

    private static boolean isDeal(Map<String, Object> record) {
        return record != null && "approved".equals(record.get("status")) && TermKind.DEAL.name().equals(record.get("kind"));
    }

    private static Map<EventSignal, Map<String, Object>> decided(List<EventSignal> events,
                                                                 Map<String, Map<String, Object>> records, Instant newest) {
        Map<EventSignal, Map<String, Object>> output = new LinkedHashMap<>();
        events.stream().filter(event -> isDeal(records.get(event.id())) && !event.publishedAt().isAfter(newest))
                .forEach(event -> output.put(event, records.get(event.id())));
        return output;
    }

    /** The open deal this filing continues, as it stood before the filing; null when the filing starts a deal. */
    private static Deal dealBefore(EventSignal event, Context context) {
        List<EventSignal> company = context.byCompany().getOrDefault(companyKey(event), List.of()).stream()
                .filter(item -> !item.id().equals(event.id())).toList();
        List<Deal> earlier = Deal.assemble(companyKey(event), decided(company, context.records(), event.publishedAt()));
        Deal last = earlier.isEmpty() ? null : earlier.get(earlier.size() - 1);
        return last == null || last.status().ended() ? null : last;
    }

    private static Optional<Deal> dealOf(EventSignal event, Context context) {
        return context.deals().getOrDefault(companyKey(event), List.of()).stream().filter(deal -> deal.contains(event)).findFirst();
    }

    /** SEC keys end with the company's CIK, which stays the same when the ticker is unknown or changes. */
    private static String companyKey(EventSignal event) {
        String key = event.raw().naturalKey();
        return event.raw().collector() + "|" + ("sec".equals(event.raw().collector())
                ? key.substring(key.lastIndexOf('|') + 1) : event.ticker());
    }

    /** Other filings that may have changed the terms. A reviewer has to confirm each one, or record the change. */
    private static List<EventSignal> followUps(EventSignal event, Context context) {
        if (!context.byCompany().containsKey(companyKey(event))) {
            return List.of();
        }
        Deal deal = dealBefore(event, context);
        List<EventSignal> basis = new ArrayList<>(List.of(event));
        if (deal != null) {
            deal.steps().forEach(step -> basis.add(step.event()));
        }
        return laterFilings(deal == null ? event : deal.first().event(), basis, context).stream()
                .filter(later -> !later.id().equals(event.id())).toList();
    }

    private static List<EventSignal> laterFilings(EventSignal start, List<EventSignal> basis, Context context) {
        return context.after(start).filter(later -> !isDeal(context.records().get(later.id())))
                .filter(later -> basis.stream().anyMatch(event -> amends(later, event))
                        || mayChangeDeal(later, context.records().getOrDefault(later.id(), Map.of()))).toList();
    }

    /** Filings that a reviewer has checked against this one, or decided on themselves. */
    private static Set<String> confirmed(EventSignal event, Map<String, Object> record, Context context) {
        Set<String> output = new HashSet<>(Json.strings(record.get("confirmed")));
        List<Deal> company = context.deals().getOrDefault(companyKey(event), List.of());
        company.stream().flatMap(deal -> deal.steps().stream())
                .forEach(step -> output.addAll(Json.strings(step.record().get("confirmed"))));
        for (EventSignal other : context.byCompany().getOrDefault(companyKey(event), List.of())) {
            Map<String, Object> decision = context.records().getOrDefault(other.id(), Map.of());
            if (reviewed(Json.text(decision.get("status"), "")) && other.contentHash().equals(decision.get("contentHash"))) {
                output.add(versionKey(other));
            }
        }
        return output;
    }

    /**
     * A new price is not always recognised in the text, so finding none proves nothing. A filing is passed over
     * only when its form and items have no bearing on a deal, or when it was read and never mentions one.
     */
    private static boolean mayChangeDeal(EventSignal later, Map<String, Object> record) {
        String form = later.raw().formType();
        if (form.startsWith("8-K")) {
            return later.raw().itemCodes().stream().anyMatch(TERM_ITEMS::contains)
                    && !Boolean.FALSE.equals(record.get("mentionsDeal"));
        }
        return later.category() == EventCategory.M_AND_A || later.category() == EventCategory.SUSPENSION
                || form.startsWith("SCHEDULE 13D");
    }

    private static boolean amends(EventSignal later, EventSignal event) {
        String form = event.raw().formType().replaceAll("/A$", "");
        if (form.isEmpty()) {
            return later.classification().correction() && later.category() == event.category();
        }
        if (!later.raw().formType().equals(form + "/A")) {
            return false;
        }
        // An 8-K/A often belongs to an unrelated 8-K, so it has to report one of the same items.
        return !form.startsWith("8-K") || later.raw().itemCodes().stream()
                .anyMatch(code -> !"9.01".equals(code) && event.raw().itemCodes().contains(code));
    }

    private Hold hold(EventSignal event, Map<String, Object> record, Context context) {
        boolean approved = "approved".equals(record.get("status"));
        if (approved && !isDeal(record) && context.after(event).anyMatch(later -> {
            Map<String, Object> other = context.records().getOrDefault(later.id(), Map.of());
            return "approved".equals(other.get("status")) && record.get("kind").equals(other.get("kind"));
        })) {
            return Hold.SUPERSEDED;
        }
        if (!event.contentHash().equals(record.get("contentHash"))) {
            return Hold.REVISED;
        }
        if (!approved) {
            return null;
        }
        if (isDeal(record)) {
            Deal deal = dealOf(event, context).orElse(null);
            if (deal == null) {
                return null;
            }
            Hold hold = hold(deal, context);
            return deal.latest().event().id().equals(event.id()) || hold == Hold.ENDED ? hold : Hold.SUPERSEDED;
        }
        List<String> confirmed = Json.strings(record.get("confirmed"));
        return followUps(event, context).stream().filter(later -> amends(later, event))
                .allMatch(later -> confirmed.contains(versionKey(later))) ? null : Hold.UNCONFIRMED;
    }

    private Hold hold(Deal deal, Context context) {
        if (!Deal.hasOffer(deal.terms()) || deal.steps().stream()
                .anyMatch(step -> !step.event().contentHash().equals(step.record().get("contentHash")))) {
            return Hold.REVISED;
        }
        if (deal.status().ended()) {
            return Hold.ENDED;
        }
        EventSignal latest = deal.latest().event();
        Set<String> confirmed = confirmed(latest, deal.latest().record(), context);
        if (!filings(deal, context).stream().allMatch(later -> confirmed.contains(versionKey(later)))) {
            return Hold.UNCONFIRMED;
        }
        return deal.endDate() != null && deal.endDate().isBefore(LocalDate.now(clock.withZone(latest.market().zone())))
                ? Hold.OVERDUE : null;
    }

    /** Filings of the same company during the deal that may concern it, without those already part of it. */
    private static List<EventSignal> filings(Deal deal, Context context) {
        Instant end = deal.status().ended() ? deal.latest().event().publishedAt() : Instant.MAX;
        return laterFilings(deal.first().event(), deal.steps().stream().map(Deal.Step::event).toList(), context).stream()
                .filter(later -> !later.publishedAt().isAfter(end)).toList();
    }

    // --- Publication --------------------------------------------------------------------------------------

    /** Approved terms of one event. With a {@code hold} they must not be used in calculations. */
    public record Published(EventSignal event, TermKind kind, List<Map<String, Object>> fields, Instant reviewedAt, Hold hold) {
        public Double number(TermField field) {
            return value(field) instanceof Number number ? number.doubleValue() : null;
        }

        public String text(TermField field) {
            return Json.text(value(field));
        }

        private Object value(TermField field) {
            return fields.stream().filter(item -> field.name().equals(item.get("field"))).findFirst()
                    .map(item -> item.get("value")).orElse(null);
        }
    }

    public Optional<Published> published(EventSignal event) {
        return published(event, context());
    }

    private Optional<Published> published(EventSignal event, Context context) {
        return Optional.ofNullable(context.records().get(event.id()))
                .filter(record -> "approved".equals(record.get("status")))
                .map(record -> {
                    Hold hold = hold(event, record, context);
                    // The last filing of a deal shows all terms in force, not only those it changed.
                    List<Map<String, Object>> fields = dealOf(event, context)
                            .filter(deal -> deal.latest().event().id().equals(event.id()))
                            .map(deal -> List.copyOf(deal.terms().values())).orElse(Json.maps(record.get("fields")));
                    return new Published(event, TermKind.fromCode(Json.text(record.get("kind"))), fields,
                            Json.instant(record.get("reviewedAt")), hold);
                });
    }

    /** One entry per buyback decision, and one per deal: the filing that started it. */
    public List<Published> published(List<EventSignal> visible, TermKind kind) {
        Context context = context();
        return visible.stream().flatMap(event -> published(event, context).stream())
                .filter(item -> item.kind() == kind && !continuesDeal(item.event(), context)).toList();
    }

    private static boolean continuesDeal(EventSignal event, Context context) {
        return dealOf(event, context).filter(deal -> !deal.first().event().id().equals(event.id())).isPresent();
    }

    /** A deal with everything a page needs. {@code terms} belongs to its last reviewed filing. */
    public record DealView(Deal deal, Hold hold, List<EventSignal> filings, Published terms) {
    }

    /** All deals, without decisions on filings published after {@code newest}. */
    public List<DealView> deals(Instant newest) {
        Context context = context(newest);
        return context.deals().values().stream().flatMap(List::stream).map(deal -> view(deal, newest, context)).toList();
    }

    private DealView view(Deal deal, Instant newest, Context context) {
        List<EventSignal> filings = filings(deal, context).stream().filter(item -> !item.publishedAt().isAfter(newest)).toList();
        return new DealView(deal, hold(deal, context), filings, published(deal.latest().event(), context).orElseThrow());
    }

    /**
     * When each event was first approved as this kind. Later corrections do not change what readers could
     * see at the time, so decisions that were replaced since are included.
     */
    public Map<String, Instant> firstApprovals(TermKind kind) {
        Map<String, Instant> output = new HashMap<>();
        Context context = context();
        Set<String> continued = context.events().stream().filter(event -> continuesDeal(event, context))
                .map(EventSignal::id).collect(Collectors.toSet());
        for (Map<String, Object> record : records.list(item -> !continued.contains(String.valueOf(item.get("eventId"))))) {
            Stream.concat(Json.maps(record.get("revisions")).stream(), Stream.of(record))
                    .filter(item -> "approved".equals(item.get("status")) && kind.name().equals(item.get("kind")))
                    .map(item -> Json.instant(item.get("reviewedAt")))
                    .min(Comparator.naturalOrder())
                    .ifPresent(at -> output.put(String.valueOf(record.get("eventId")), at));
        }
        return output;
    }
}
