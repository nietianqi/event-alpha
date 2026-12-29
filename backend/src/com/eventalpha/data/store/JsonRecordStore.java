package com.eventalpha.data.store;

import com.eventalpha.api.JsonUtil;
import com.eventalpha.data.Json;
import com.eventalpha.data.source.MiniJsonParser;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Small keyed collection saved as one JSON file. A change is written to a temporary file, flushed and then
 * swapped in, and memory only changes after the write succeeded. An unreadable file stops the start-up
 * instead of being treated as empty, because the next save would erase it.
 */
public final class JsonRecordStore {
    private final Path file;
    private final List<String> keyFields;
    private LinkedHashMap<String, Map<String, Object>> records = new LinkedHashMap<>();

    public JsonRecordStore(Path file, String... keyFields) {
        this.file = file;
        this.keyFields = List.of(keyFields);
        if (!Files.exists(file)) {
            return;
        }
        try {
            Map<String, Object> root = Json.map(MiniJsonParser.parse(Files.readString(file, StandardCharsets.UTF_8)));
            if (!(root.get("items") instanceof List<?>)) {
                throw new IllegalArgumentException("missing items list");
            }
            for (Map<String, Object> item : Json.maps(root.get("items"))) {
                records.put(keyOf(item), item);
            }
        } catch (IOException | RuntimeException exception) {
            throw new IllegalStateException("数据文件无法读取：" + file + "（" + exception.getMessage()
                    + "）。请从备份恢复，或先把它移走。", exception);
        }
    }

    private String keyOf(Map<String, Object> record) {
        StringBuilder key = new StringBuilder();
        for (String field : keyFields) {
            String value = Json.text(record.get(field));
            if (value == null) {
                throw new IllegalArgumentException(field + " is required");
            }
            key.append(value).append('\u001f');
        }
        return key.toString();
    }

    public synchronized List<Map<String, Object>> list(Predicate<Map<String, Object>> filter) {
        return records.values().stream().filter(filter).<Map<String, Object>>map(LinkedHashMap::new).toList();
    }

    public List<Map<String, Object>> listByUser(String userId) {
        return list(record -> userId.equals(record.get("userId")));
    }

    public synchronized Optional<Map<String, Object>> find(Predicate<Map<String, Object>> filter) {
        return records.values().stream().filter(filter).findFirst().map(LinkedHashMap::new);
    }

    public void put(Map<String, Object> record) {
        update(List.of(record), existing -> false);
    }

    public void remove(Predicate<Map<String, Object>> filter) {
        update(List.of(), filter);
    }

    /** Removes the matching records and adds the given ones in a single write. */
    public synchronized void update(Collection<Map<String, Object>> additions, Predicate<Map<String, Object>> removals) {
        LinkedHashMap<String, Map<String, Object>> next = new LinkedHashMap<>(records);
        boolean removed = next.values().removeIf(removals);
        if (!removed && additions.isEmpty()) {
            return;
        }
        for (Map<String, Object> addition : additions) {
            next.put(keyOf(addition), new LinkedHashMap<>(addition));
        }
        write(next);
        records = next;
    }

    private void write(Map<String, Map<String, Object>> content) {
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Files.createDirectories(file.getParent());
            byte[] bytes = JsonUtil.toJson(Map.of("items", List.copyOf(content.values()))).getBytes(StandardCharsets.UTF_8);
            try (FileChannel channel = FileChannel.open(temporary, StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
                ByteBuffer buffer = ByteBuffer.wrap(bytes);
                while (buffer.hasRemaining()) {
                    channel.write(buffer);
                }
                channel.force(true);
            }
            try {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot save " + file.getFileName() + ": " + exception.getMessage(), exception);
        }
    }
}
