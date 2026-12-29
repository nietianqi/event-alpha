package com.eventalpha.data.store;

import com.eventalpha.api.JsonUtil;
import com.eventalpha.data.Json;
import com.eventalpha.data.source.EventClassifier;
import com.eventalpha.data.source.MiniJsonParser;
import com.eventalpha.model.Classification;
import com.eventalpha.model.EventSignal;
import com.eventalpha.model.RawDisclosure;
import com.eventalpha.model.ScoreBreakdown;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Append-only event history: one JSON line per event version, never rewritten.
 *
 * <p>The latest version of each event is held in memory; older versions stay on disk and are
 * read back through the offsets kept in {@link #offsets}.
 */
public final class EventHistoryStore implements AutoCloseable {
    public static final String FILE_NAME = "event_history.jsonl";

    private final Path file;
    private final Clock clock;
    private final FileChannel lockChannel;
    private final FileLock lock;
    private final Map<String, EventSignal> latest = new LinkedHashMap<>();
    private final Map<String, List<Long>> offsets = new HashMap<>();
    private long size;
    private int versionCount;
    private int skippedLines;
    private Instant lastAppendAt;
    private volatile List<EventSignal> snapshot = List.of();

    public EventHistoryStore(Path storageDir, Clock clock) {
        this.file = storageDir.resolve(FILE_NAME);
        this.clock = clock;
        try {
            Files.createDirectories(storageDir);
            this.lockChannel = FileChannel.open(storageDir.resolve("event_history.lock"),
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE);
            this.lock = acquireLock();
            load();
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot open event history " + file + ": " + exception.getMessage(), exception);
        }
    }

    private FileLock acquireLock() throws IOException {
        FileLock acquired;
        try {
            acquired = lockChannel.tryLock();
        } catch (OverlappingFileLockException exception) {
            acquired = null;
        }
        if (acquired == null) {
            lockChannel.close();
            throw new IllegalStateException("另一个后端正在使用事件库 " + file + "，请先关闭它再启动。");
        }
        return acquired;
    }

    private void load() throws IOException {
        if (!Files.exists(file)) {
            return;
        }
        byte[] tail;
        try (RandomAccessFile input = new RandomAccessFile(file.toFile(), "r")) {
            byte[] buffer = new byte[1 << 20];
            ByteArrayOutputStream line = new ByteArrayOutputStream();
            long lineStart = 0;
            long position = 0;
            int read;
            while ((read = input.read(buffer)) > 0) {
                int from = 0;
                for (int index = 0; index < read; index++) {
                    if (buffer[index] == '\n') {
                        line.write(buffer, from, index - from);
                        indexLine(line.toByteArray(), lineStart);
                        line.reset();
                        from = index + 1;
                        lineStart = position + from;
                    }
                }
                line.write(buffer, from, read - from);
                position += read;
            }
            size = lineStart;
            tail = line.toByteArray();
        }
        if (tail.length > 0) {
            recoverTail(tail);
        }
        publishSnapshot();
    }

    /** A crash can leave a half-written last line. Keep its bytes in a side file and continue after the last good line. */
    private void recoverTail(byte[] tail) throws IOException {
        Path side = file.resolveSibling(FILE_NAME + ".partial-" + clock.millis());
        Files.write(side, tail, StandardOpenOption.CREATE_NEW);
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.WRITE)) {
            channel.truncate(size);
            channel.force(true);
        }
        skippedLines++;
        System.err.println("[EventHistory] last line was incomplete, saved to " + side.getFileName());
    }

    private void indexLine(byte[] bytes, long offset) {
        String text = new String(bytes, StandardCharsets.UTF_8).trim();
        if (text.isEmpty()) {
            return;
        }
        try {
            EventSignal event = EventSignalRecordMapper.fromRecord(Json.map(MiniJsonParser.parse(text)));
            remember(event, offset);
        } catch (RuntimeException exception) {
            skippedLines++;
            System.err.println("[EventHistory] unreadable line at byte " + offset + ": " + exception.getMessage());
        }
    }

    private void remember(EventSignal event, long offset) {
        latest.put(event.id(), event);
        offsets.computeIfAbsent(event.id(), key -> new ArrayList<>(1)).add(offset);
        versionCount++;
        lastAppendAt = event.recordedAt();
    }

    /** Records newly captured disclosures. Unchanged ones write nothing. Returns the versions that were added. */
    public List<EventSignal> record(Collection<RawDisclosure> disclosures) throws IOException {
        return append(disclosures, EventSignal.BASIS_LIVE, clock.instant());
    }

    /** Imports events from an old snapshot file; events that are already known are left alone. */
    public List<EventSignal> importLegacy(Collection<RawDisclosure> disclosures, Instant snapshotTime) throws IOException {
        List<RawDisclosure> unknown;
        synchronized (this) {
            unknown = disclosures.stream().filter(raw -> !latest.containsKey(eventId(raw))).toList();
        }
        return append(unknown, EventSignal.BASIS_LEGACY, snapshotTime);
    }

    /** Re-runs the classifier over stored facts after a rule change and records the differences as new versions. */
    public List<EventSignal> reclassify() throws IOException {
        List<RawDisclosure> stale;
        synchronized (this) {
            stale = latest.values().stream()
                    .filter(event -> !EventClassifier.VERSION.equals(event.classification().classifierVersion()))
                    .map(EventSignal::raw)
                    .toList();
        }
        return append(stale, EventSignal.BASIS_LIVE, clock.instant());
    }

    private synchronized List<EventSignal> append(Collection<RawDisclosure> disclosures, String basis, Instant firstSeen)
            throws IOException {
        Instant now = clock.instant();
        LinkedHashMap<String, EventSignal> pending = new LinkedHashMap<>();
        for (RawDisclosure disclosure : disclosures) {
            String id = eventId(disclosure);
            EventSignal previous = pending.containsKey(id) ? pending.get(id) : latest.get(id);
            EventSignal next = nextVersion(id, previous, disclosure, basis, firstSeen, now);
            if (next != null) {
                pending.put(id, next);
            }
        }
        if (pending.isEmpty()) {
            return List.of();
        }

        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        List<EventSignal> added = new ArrayList<>(pending.values());
        List<Long> addedOffsets = new ArrayList<>();
        for (EventSignal event : added) {
            addedOffsets.add(size + buffer.size());
            buffer.writeBytes(JsonUtil.toJson(EventSignalRecordMapper.toRecord(event)).getBytes(StandardCharsets.UTF_8));
            buffer.write('\n');
        }
        writeDurably(buffer.toByteArray());
        for (int index = 0; index < added.size(); index++) {
            remember(added.get(index), addedOffsets.get(index));
        }
        publishSnapshot();
        return added;
    }

    private void writeDurably(byte[] bytes) throws IOException {
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
            try {
                ByteBuffer buffer = ByteBuffer.wrap(bytes);
                long position = size;
                while (buffer.hasRemaining()) {
                    position += channel.write(buffer, position);
                }
                channel.force(true);
            } catch (IOException exception) {
                channel.truncate(size);
                throw exception;
            }
        }
        size += bytes.length;
    }

    private EventSignal nextVersion(String id, EventSignal previous, RawDisclosure disclosure, String basis,
                                    Instant firstSeen, Instant now) {
        RawDisclosure raw = disclosure;
        // A ticker lookup can fail for one round; a resolved ticker is never replaced by the placeholder.
        if (previous != null && raw.ticker().startsWith("CIK") && !previous.ticker().startsWith("CIK")) {
            raw = raw.withTicker(previous.ticker());
        }
        String contentHash = contentHash(raw);
        Classification classification = EventClassifier.classify(raw);
        ScoreBreakdown score = EventClassifier.score(classification);
        if (previous == null) {
            return new EventSignal(id, raw, classification, score, 1, firstSeen, basis, now, "first_seen", contentHash);
        }
        boolean sourceChanged = !contentHash.equals(previous.contentHash());
        boolean derivedChanged = !classification.sameOutcome(previous.classification())
                || !score.equals(previous.scoreBreakdown())
                || !raw.ticker().equals(previous.ticker());
        if (!sourceChanged && !derivedChanged) {
            return null;
        }
        return new EventSignal(id, raw, classification, score, previous.version() + 1, previous.firstSeenAt(),
                previous.firstSeenBasis(), now, sourceChanged ? "source_changed" : "reclassified", contentHash);
    }

    public static String eventId(RawDisclosure raw) {
        return raw.market().code().toLowerCase() + "-"
                + Hashes.sha256(raw.collector() + "|" + raw.naturalKey()).substring(0, 20);
    }

    /** Hash of the captured listing fields. It does not cover the filing document itself, which is not downloaded. */
    static String contentHash(RawDisclosure raw) {
        return Hashes.sha256(String.join("\u001f", raw.companyName(), raw.title(), raw.summary(),
                raw.publishedAt().toString(), raw.sourceUrl(), raw.formType(),
                String.join(",", raw.itemCodes()), raw.relatedParty()));
    }

    private void publishSnapshot() {
        snapshot = List.copyOf(latest.values());
    }

    public List<EventSignal> latestEvents() {
        return snapshot;
    }

    public synchronized Optional<EventSignal> find(String id) {
        return Optional.ofNullable(latest.get(id));
    }

    public synchronized boolean contains(RawDisclosure raw) {
        return latest.containsKey(eventId(raw));
    }

    /** All recorded versions of one event, oldest first. */
    public synchronized List<EventSignal> versions(String id) throws IOException {
        List<Long> positions = offsets.getOrDefault(id, List.of());
        List<EventSignal> output = new ArrayList<>();
        if (positions.isEmpty()) {
            return output;
        }
        try (RandomAccessFile input = new RandomAccessFile(file.toFile(), "r")) {
            for (long position : positions) {
                input.seek(position);
                ByteArrayOutputStream line = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                int read;
                boolean done = false;
                while (!done && (read = input.read(buffer)) > 0) {
                    int end = 0;
                    while (end < read && buffer[end] != '\n') {
                        end++;
                    }
                    done = end < read;
                    line.write(buffer, 0, end);
                }
                output.add(EventSignalRecordMapper.fromRecord(
                        Json.map(MiniJsonParser.parse(line.toString(StandardCharsets.UTF_8)))));
            }
        }
        return output;
    }

    public synchronized Map<String, Object> stats() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("mode", "append_only");
        payload.put("eventCount", latest.size());
        payload.put("versionCount", versionCount);
        payload.put("sizeBytes", size);
        payload.put("skippedLines", skippedLines);
        payload.put("lastAppendAt", lastAppendAt == null ? "n/a" : lastAppendAt.toString());
        return payload;
    }

    @Override
    public void close() {
        try {
            lock.release();
            lockChannel.close();
        } catch (IOException exception) {
            System.err.println("[EventHistory] lock release failed: " + exception.getMessage());
        }
    }
}
