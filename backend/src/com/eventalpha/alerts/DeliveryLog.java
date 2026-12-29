package com.eventalpha.alerts;

import com.eventalpha.api.JsonUtil;
import com.eventalpha.data.Json;
import com.eventalpha.data.source.MiniJsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/** Append-only record of alert mails. "Sent" means that the mail server accepted the message. */
final class DeliveryLog {
    private final Path file;

    DeliveryLog(Path storageDir) {
        this.file = storageDir.resolve("email_deliveries.jsonl");
    }

    synchronized void write(String type, String userId, List<Map<String, Object>> triggers, Instant sentAt, String error) {
        StringBuilder lines = new StringBuilder();
        for (Map<String, Object> trigger : triggers) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("at", sentAt.toString());
            // Changes of a deal wait for a reviewer, so they would distort the latency of new filings.
            entry.put("type", "deal".equals(trigger.get("kind")) && "instant".equals(type) ? "deal" : type);
            entry.put("userId", userId);
            entry.put("eventId", trigger.get("eventId"));
            entry.put("publishedAt", trigger.get("publishedAt"));
            entry.put("triggeredAt", trigger.get("triggeredAt"));
            entry.put("status", error == null ? "sent" : "failed");
            entry.put("error", error);
            lines.append(JsonUtil.toJson(entry)).append('\n');
        }
        try {
            Files.writeString(file, lines, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException exception) {
            System.err.println("[Mail] cannot write delivery log: " + exception.getMessage());
        }
    }

    /** Latency of instant alerts from the official publication and from the moment the event became available here. */
    synchronized Map<String, Object> report(Instant since) throws IOException {
        List<Long> fromPublication = new ArrayList<>();
        List<Long> fromAvailability = new ArrayList<>();
        int[] failed = {0};
        if (Files.exists(file)) {
            try (Stream<String> lines = Files.lines(file, StandardCharsets.UTF_8)) {
                lines.forEach(line -> {
                    Map<String, Object> entry = parse(line);
                    Instant at = Json.instant(entry.get("at"));
                    if (at == null || at.isBefore(since) || !"instant".equals(entry.get("type"))) {
                        return;
                    }
                    if (!"sent".equals(entry.get("status"))) {
                        failed[0]++;
                        return;
                    }
                    fromPublication.add(Duration.between(Json.instant(entry.get("publishedAt")), at).toSeconds());
                    fromAvailability.add(Duration.between(Json.instant(entry.get("triggeredAt")), at).toSeconds());
                });
            }
        }
        Map<String, Object> output = new LinkedHashMap<>();
        output.put("sent", fromPublication.size());
        output.put("failedAttempts", failed[0]);
        output.put("publishedToSentP50", percentile(fromPublication, 0.5));
        output.put("publishedToSentP95", percentile(fromPublication, 0.95));
        output.put("availableToSentP50", percentile(fromAvailability, 0.5));
        output.put("availableToSentP95", percentile(fromAvailability, 0.95));
        return output;
    }

    /** Nearest-rank percentile in seconds, or null without data. */
    private static Long percentile(List<Long> values, double probability) {
        if (values.isEmpty()) {
            return null;
        }
        return values.stream().sorted().skip((long) Math.ceil(probability * values.size()) - 1).findFirst().orElseThrow();
    }

    private static Map<String, Object> parse(String line) {
        try {
            return Json.map(MiniJsonParser.parse(line));
        } catch (IllegalArgumentException exception) {
            return Map.of();
        }
    }
}
