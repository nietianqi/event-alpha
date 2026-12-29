package com.eventalpha.data.source;

import com.eventalpha.api.JsonUtil;
import com.eventalpha.config.AppConfig;
import com.eventalpha.data.store.EventHistoryStore;
import java.io.IOException;
import java.net.http.HttpTimeoutException;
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
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Polls every source on a schedule and appends what is new. Sources are independent: a failure in one
 * is reported and leaves the others, and all stored events, untouched.
 */
public class IngestionService {
    private static final Duration MIN_MANUAL_INTERVAL = Duration.ofSeconds(30);
    private static final Duration HEARTBEAT = Duration.ofHours(1);

    private final List<ExternalEventCollector> collectors;
    private final EventHistoryStore store;
    private final Path logFile;
    private final int intervalSeconds;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "event-alpha-ingestion");
        thread.setDaemon(true);
        return thread;
    });
    private final Map<String, SourceState> states = new LinkedHashMap<>();
    private volatile Instant lastRunAt;

    private static final class SourceState {
        private String status = "waiting";
        private String detail = "";
        private List<String> warnings = List.of();
        private int lastCount;
        private int lastAdded;
        private Instant lastSuccessAt;
        private Instant loggedAt;
        private String loggedKey = "";
    }

    public IngestionService(List<ExternalEventCollector> collectors, EventHistoryStore store,
                            AppConfig config) {
        this.collectors = List.copyOf(collectors);
        this.store = store;
        this.logFile = config.storageDir().resolve("ingestion_log.jsonl");
        this.intervalSeconds = config.integer("EVENT_ALPHA_INGEST_INTERVAL_SEC", 60, 15, 3600);
        for (ExternalEventCollector collector : collectors) {
            states.put(collector.name(), new SourceState());
        }
    }

    public void start() {
        // A fixed delay avoids a burst of catch-up runs after the computer wakes from sleep.
        scheduler.scheduleWithFixedDelay(this::runSafely, 0, intervalSeconds, TimeUnit.SECONDS);
    }

    public void stop() {
        scheduler.shutdownNow();
    }

    /** Queues a run on the polling thread; ignored when one ran in the last 30 seconds. */
    public void requestRefresh() {
        Instant now = Instant.now();
        synchronized (states) {
            if (lastRunAt != null && Duration.between(lastRunAt, now).compareTo(MIN_MANUAL_INTERVAL) < 0) {
                return;
            }
            lastRunAt = now;
        }
        scheduler.execute(this::runSafely);
    }

    private void runSafely() {
        try {
            runOnce();
        } catch (RuntimeException exception) {
            // An exception that escapes would silently cancel the schedule.
            System.err.println("[Ingestion] run failed: " + exception);
        }
    }

    synchronized void runOnce() {
        lastRunAt = Instant.now();
        for (ExternalEventCollector collector : collectors) {
            SourceState state = states.get(collector.name());
            try {
                ExternalEventCollector.Result result = collector.collect(store::contains);
                int added = store.record(result.items()).size();
                result.commit().run();
                update(state, result.warnings().isEmpty() ? "ok" : "warning", result.notice(), result.warnings(),
                        result.items().size(), added);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception exception) {
                String message = describe(exception);
                update(state, "error", message, List.of(), 0, 0);
            }
            log(collector.name(), state);
        }
    }

    /** Connection failures usually carry no message. */
    private static String describe(Exception exception) {
        if (exception instanceof HttpTimeoutException) {
            return "连接超时";
        }
        if (exception.getMessage() == null) {
            return exception instanceof IOException ? "网络连接失败" : exception.getClass().getSimpleName();
        }
        return exception.getMessage();
    }

    private void update(SourceState state, String status, String detail, List<String> warnings, int count, int added) {
        synchronized (states) {
            state.status = status;
            state.detail = detail;
            state.warnings = List.copyOf(warnings);
            state.lastCount = count;
            state.lastAdded = added;
            if (!"error".equals(status)) {
                state.lastSuccessAt = Instant.now();
            }
        }
    }

    /** Keeps evidence of uptime and gaps: every status change, every run that added events, and an hourly heartbeat. */
    private void log(String source, SourceState state) {
        Instant now = Instant.now();
        String key = state.status + state.detail + state.warnings;
        boolean heartbeatDue = state.loggedAt == null || state.loggedAt.plus(HEARTBEAT).isBefore(now);
        if (key.equals(state.loggedKey) && state.lastAdded == 0 && !heartbeatDue) {
            return;
        }
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("at", now.toString());
        entry.put("source", source);
        entry.put("status", state.status);
        entry.put("listed", state.lastCount);
        entry.put("added", state.lastAdded);
        entry.put("detail", state.detail);
        entry.put("warnings", state.warnings);
        try {
            Files.writeString(logFile, JsonUtil.toJson(entry) + "\n", StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            state.loggedKey = key;
            state.loggedAt = now;
        } catch (IOException exception) {
            System.err.println("[Ingestion] cannot write log: " + exception.getMessage());
        }
    }

    public Map<String, Object> status() {
        Instant latestSuccess = null;
        List<Map<String, Object>> sources = new ArrayList<>();
        synchronized (states) {
            for (Map.Entry<String, SourceState> entry : states.entrySet()) {
                SourceState state = entry.getValue();
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("source", entry.getKey());
                row.put("status", state.status);
                row.put("count", state.lastCount);
                row.put("added", state.lastAdded);
                row.put("detail", state.detail);
                row.put("warnings", state.warnings);
                row.put("lastSuccessAt", state.lastSuccessAt == null ? "n/a" : state.lastSuccessAt.toString());
                sources.add(row);
                if (state.lastSuccessAt != null && (latestSuccess == null || state.lastSuccessAt.isAfter(latestSuccess))) {
                    latestSuccess = state.lastSuccessAt;
                }
            }
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("started", lastRunAt != null);
        payload.put("intervalSeconds", intervalSeconds);
        payload.put("lastRunAt", lastRunAt == null ? "n/a" : lastRunAt.toString());
        payload.put("lastSuccessAt", latestSuccess == null ? "n/a" : latestSuccess.toString());
        payload.put("sources", sources);
        return payload;
    }
}
