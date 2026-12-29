package com.eventalpha.ops;

import com.eventalpha.data.Json;
import com.eventalpha.data.store.Hashes;
import com.eventalpha.data.store.JsonRecordStore;
import com.eventalpha.model.EventSignal;
import com.eventalpha.research.Proportion;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A random sample of 100 events that a reviewer checks against the originals to measure accuracy. */
public final class ClassificationAudit {
    private static final int SAMPLE_SIZE = 100;
    private static final Duration WINDOW = Duration.ofDays(30);

    private final JsonRecordStore records;
    private final Clock clock;

    public ClassificationAudit(Path storageDir, Clock clock) {
        this.records = new JsonRecordStore(storageDir.resolve("classification_audit.db.json"), "round", "eventId");
        this.clock = clock;
    }

    /** Draws a new sample. Earlier rounds stay in the file. */
    public synchronized void start(List<EventSignal> events) {
        Instant now = clock.instant();
        String round = now.toString();
        List<Map<String, Object>> sample = events.stream()
                .filter(event -> event.publishedAt().isAfter(now.minus(WINDOW)))
                .sorted(Comparator.comparing((EventSignal event) -> Hashes.sha256(round + event.id())))
                .limit(SAMPLE_SIZE)
                .map(event -> {
                    Map<String, Object> record = new LinkedHashMap<>();
                    record.put("round", round);
                    record.put("eventId", event.id());
                    record.put("market", event.market().code());
                    record.put("ticker", event.ticker());
                    record.put("companyName", event.companyName());
                    record.put("title", event.title());
                    record.put("sourceUrl", event.raw().sourceUrl());
                    record.put("category", event.category().label());
                    record.put("label", event.classification().label());
                    record.put("classifierVersion", event.classification().classifierVersion());
                    record.put("verdict", null);
                    return record;
                }).toList();
        if (sample.isEmpty()) {
            throw new IllegalArgumentException("最近 30 天没有事件，无法抽样");
        }
        records.update(sample, existing -> false);
    }

    public synchronized void judge(String reviewerId, String eventId, String verdict) {
        if (!List.of("correct", "wrong").contains(verdict == null ? "" : verdict)) {
            throw new IllegalArgumentException("请选择正确或错误");
        }
        Map<String, Object> record = current().stream().filter(item -> item.get("eventId").equals(eventId)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("这条事件不在当前样本中"));
        record.put("verdict", verdict);
        record.put("reviewerId", reviewerId);
        record.put("reviewedAt", clock.instant().toString());
        records.put(record);
    }

    private List<Map<String, Object>> current() {
        List<Map<String, Object>> all = records.list(item -> true);
        String latest = all.stream().map(item -> String.valueOf(item.get("round"))).max(Comparator.naturalOrder()).orElse("");
        return new ArrayList<>(all.stream().filter(item -> latest.equals(item.get("round"))).toList());
    }

    public Map<String, Object> report() {
        List<Map<String, Object>> sample = current();
        long judged = sample.stream().filter(item -> item.get("verdict") != null).count();
        long correct = sample.stream().filter(item -> "correct".equals(item.get("verdict"))).count();
        Map<String, Object> output = new LinkedHashMap<>();
        output.put("round", sample.isEmpty() ? null : Json.text(sample.get(0).get("round")));
        output.put("size", sample.size());
        output.put("judged", judged);
        output.put("correct", correct);
        if (judged > 0) {
            double[] interval = Proportion.wilson95(correct, judged);
            output.put("accuracy", (double) correct / judged);
            output.put("accuracyLow", interval[0]);
            output.put("accuracyHigh", interval[1]);
        }
        output.put("items", sample);
        return output;
    }
}
