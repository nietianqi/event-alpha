package com.eventalpha.ops;

import com.eventalpha.data.Json;
import com.eventalpha.data.source.MiniJsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Reads the collection log to show how long each source has run without a gap. Only runs without a warning
 * count, because a warning means that filings may be missing. A page that changed its format can also look
 * like a quiet day, so passing needs new events as well.
 */
public final class UptimeReport {
    private static final Duration WINDOW = Duration.ofDays(14);
    /** A healthy source writes at least one line an hour. */
    private static final Duration MAX_GAP = Duration.ofMinutes(75);
    /** Two weeks have ten business days; this leaves room for holidays. */
    private static final int MIN_DAYS_WITH_EVENTS = 7;
    private static final Duration MAX_QUIET = Duration.ofDays(7);

    private UptimeReport() {
    }

    public static List<Map<String, Object>> read(Path storageDir, List<String> sources, Clock clock) throws IOException {
        Instant now = clock.instant();
        Map<String, History> histories = new LinkedHashMap<>();
        sources.forEach(source -> histories.put(source, new History()));
        Path file = storageDir.resolve("ingestion_log.jsonl");
        if (Files.exists(file)) {
            try (Stream<String> lines = Files.lines(file, StandardCharsets.UTF_8)) {
                lines.forEach(line -> {
                    Map<String, Object> entry = parse(line);
                    Instant at = Json.instant(entry.get("at"));
                    History history = histories.get(Json.text(entry.get("source"), ""));
                    if (history == null || at == null) {
                        return;
                    }
                    if ("ok".equals(entry.get("status"))) {
                        history.clean.add(at);
                    } else if (at.isAfter(now.minus(WINDOW))) {
                        history.problems++;
                    }
                    int added = Json.integer(entry.get("added"), 0);
                    if (added > 0 && at.isAfter(now.minus(WINDOW))) {
                        history.added += added;
                        history.daysWithEvents.add(LocalDate.ofInstant(at, ZoneOffset.UTC));
                        history.lastAddedAt = at;
                    }
                });
            }
        }
        List<Map<String, Object>> output = new ArrayList<>();
        histories.forEach((source, history) -> output.add(describe(source, history, now)));
        return output;
    }

    private static final class History {
        private final List<Instant> clean = new ArrayList<>();
        private final Set<LocalDate> daysWithEvents = new HashSet<>();
        private Instant lastAddedAt;
        private int added;
        private int problems;
    }

    private static Map<String, Object> describe(String source, History history, Instant now) {
        Instant runningSince = null;
        Instant previous = null;
        int gaps = 0;
        for (Instant time : history.clean) {
            if (previous == null || Duration.between(previous, time).compareTo(MAX_GAP) > 0) {
                if (previous != null && time.isAfter(now.minus(WINDOW))) {
                    gaps++;
                }
                runningSince = time;
            }
            previous = time;
        }
        boolean stopped = previous == null || Duration.between(previous, now).compareTo(MAX_GAP) > 0;
        Duration run = stopped ? Duration.ZERO : Duration.between(runningSince, now);
        Map<String, Object> output = new LinkedHashMap<>();
        output.put("source", source);
        output.put("continuousHours", run.toHours());
        output.put("runningSince", stopped ? null : runningSince.toString());
        output.put("gapsIn14Days", gaps);
        output.put("problemsIn14Days", history.problems);
        output.put("addedIn14Days", history.added);
        output.put("daysWithEvents", history.daysWithEvents.size());
        output.put("minDaysWithEvents", MIN_DAYS_WITH_EVENTS);
        output.put("lastAddedAt", history.lastAddedAt == null ? null : history.lastAddedAt.toString());
        output.put("passed", run.compareTo(WINDOW) >= 0 && history.daysWithEvents.size() >= MIN_DAYS_WITH_EVENTS
                && !history.lastAddedAt.isBefore(now.minus(MAX_QUIET)));
        return output;
    }

    private static Map<String, Object> parse(String line) {
        try {
            return Json.map(MiniJsonParser.parse(line));
        } catch (IllegalArgumentException exception) {
            return Map.of();
        }
    }
}
