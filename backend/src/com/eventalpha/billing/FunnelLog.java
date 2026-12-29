package com.eventalpha.billing;

import com.eventalpha.api.JsonUtil;
import com.eventalpha.data.Json;
import com.eventalpha.data.source.MiniJsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/** Append-only record of upgrade steps, read back only for the operator's conversion report. */
public final class FunnelLog {
    private static final List<String> STEPS = List.of("upgrade_modal_open", "checkout_start", "checkout_opened", "payment_success");
    private static final long MAX_BYTES = 50L * 1024 * 1024;

    private final Path file;

    public FunnelLog(Path storageDir) {
        this.file = storageDir.resolve("funnel_events.jsonl");
    }

    public synchronized void track(String userId, String step, String sessionId, String source) throws IOException {
        if (!STEPS.contains(step)) {
            throw new IllegalArgumentException("Unknown step");
        }
        if (sessionId == null || sessionId.length() > 64 || source != null && source.length() > 64) {
            throw new IllegalArgumentException("sessionId is required and fields are limited to 64 characters");
        }
        if (Files.exists(file) && Files.size(file) > MAX_BYTES) {
            return;
        }
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("at", Instant.now().toString());
        entry.put("userId", userId);
        entry.put("step", step);
        entry.put("sessionId", sessionId);
        entry.put("source", source);
        Files.createDirectories(file.getParent());
        Files.writeString(file, JsonUtil.toJson(entry) + "\n", StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    public synchronized Map<String, Object> report(Instant since) throws IOException {
        Map<String, Set<String>> sessionsByStep = new LinkedHashMap<>();
        STEPS.forEach(step -> sessionsByStep.put(step, new HashSet<>()));
        if (Files.exists(file)) {
            try (Stream<String> lines = Files.lines(file, StandardCharsets.UTF_8)) {
                lines.forEach(line -> {
                    Map<String, Object> entry = parse(line);
                    Instant at = Json.instant(entry.get("at"));
                    Set<String> sessions = sessionsByStep.get(Json.text(entry.get("step"), ""));
                    if (at != null && !at.isBefore(since) && sessions != null) {
                        sessions.add(String.valueOf(entry.get("sessionId")));
                    }
                });
            }
        }
        List<Map<String, Object>> steps = new ArrayList<>();
        sessionsByStep.forEach((step, sessions) -> steps.add(Map.of("step", step, "sessions", sessions.size())));
        return Map.of("since", since.toString(), "steps", steps);
    }

    private static Map<String, Object> parse(String line) {
        try {
            return Json.map(MiniJsonParser.parse(line));
        } catch (IllegalArgumentException exception) {
            return Map.of();
        }
    }
}
