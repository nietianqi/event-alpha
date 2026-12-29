package com.eventalpha.config;

import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

/**
 * Runtime settings. Environment variables win over backend/config.local.properties,
 * which is git-ignored so secrets never reach the repository.
 */
public final class AppConfig {
    private static final String LOCAL_FILE = "config.local.properties";

    private final Map<String, String> values;
    private final Path storageDir;

    private AppConfig(Map<String, String> values, Path storageDir) {
        this.values = values;
        this.storageDir = storageDir;
    }

    public static AppConfig load() {
        Path backendDir = detectBackendDir(Path.of("").toAbsolutePath());
        Map<String, String> merged = new LinkedHashMap<>(readProperties(backendDir.resolve(LOCAL_FILE)));
        merged.putAll(System.getenv());
        String configured = merged.get("EVENT_ALPHA_STORAGE_DIR");
        Path storage = configured == null || configured.isBlank()
                ? backendDir.resolve("storage")
                : Path.of(configured.trim()).toAbsolutePath();
        return new AppConfig(merged, storage);
    }

    public static AppConfig of(Map<String, String> values, Path storageDir) {
        return new AppConfig(new LinkedHashMap<>(values), storageDir);
    }

    /** The server can be started from the repository root or from backend/; both must share one storage folder. */
    static Path detectBackendDir(Path workingDir) {
        if (Files.isDirectory(workingDir.resolve("src").resolve("com").resolve("eventalpha"))) {
            return workingDir;
        }
        return workingDir.resolve("backend");
    }

    private static Map<String, String> readProperties(Path file) {
        Map<String, String> output = new LinkedHashMap<>();
        if (!Files.exists(file)) {
            return output;
        }
        try {
            String text = Files.readString(file, StandardCharsets.UTF_8);
            if (text.startsWith("\uFEFF")) {
                text = text.substring(1);
            }
            Properties properties = new Properties();
            properties.load(new StringReader(text));
            for (String name : properties.stringPropertyNames()) {
                output.put(name, properties.getProperty(name));
            }
            return output;
        } catch (IOException | IllegalArgumentException exception) {
            throw new IllegalStateException("Cannot read " + file + ": " + exception.getMessage(), exception);
        }
    }

    public Path storageDir() {
        return storageDir;
    }

    /** Returns null when the setting is missing or blank. */
    public String get(String name) {
        String value = values.get(name);
        return value == null || value.isBlank() ? null : value.trim();
    }

    public String get(String name, String fallback) {
        String value = get(name);
        return value == null ? fallback : value;
    }

    public boolean flag(String name) {
        return "true".equalsIgnoreCase(get(name, "false"));
    }

    public int integer(String name, int fallback, int min, int max) {
        String value = get(name);
        if (value == null) {
            return fallback;
        }
        try {
            return Math.max(min, Math.min(max, Integer.parseInt(value)));
        } catch (NumberFormatException exception) {
            throw new IllegalStateException(name + " must be an integer");
        }
    }

    public List<String> list(String name, String fallback) {
        return List.of(get(name, fallback).split(",")).stream()
                .map(item -> item.trim().toLowerCase(Locale.ROOT))
                .filter(item -> !item.isEmpty())
                .toList();
    }
}
