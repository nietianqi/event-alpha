package com.eventalpha.data.source;

import com.eventalpha.data.Json;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/** CIK to ticker lookup from SEC's company_tickers.json, cached on disk and refreshed once a day. */
final class SecTickerDirectory {
    private static final Duration MAX_AGE = Duration.ofHours(24);
    private static final Duration RETRY_AFTER = Duration.ofMinutes(15);

    private final Path cacheFile;
    private final String url;
    private Map<Long, String> tickers = Map.of();
    private Instant loadedAt = Instant.EPOCH;
    private Instant lastAttemptAt = Instant.EPOCH;

    SecTickerDirectory(Path cacheFile, String url) {
        this.cacheFile = cacheFile;
        this.url = url;
        try {
            if (Files.exists(cacheFile)) {
                tickers = parse(Files.readString(cacheFile, StandardCharsets.UTF_8));
                loadedAt = Files.getLastModifiedTime(cacheFile).toInstant();
            }
        } catch (IOException | RuntimeException exception) {
            System.err.println("[SEC] ticker cache is unreadable and will be downloaded again: " + exception.getMessage());
        }
    }

    /** Returns a warning when the list could not be refreshed, otherwise null. */
    String refresh(SourceHttp http, String userAgent) throws InterruptedException {
        Instant now = Instant.now();
        if (loadedAt.plus(MAX_AGE).isAfter(now) && !tickers.isEmpty()) {
            return null;
        }
        if (lastAttemptAt.plus(RETRY_AFTER).isAfter(now)) {
            return tickers.isEmpty() ? "股票代码对照表还没有下载成功，美股暂时显示 CIK 编号" : null;
        }
        lastAttemptAt = now;
        try {
            String json = http.get(url, userAgent, "application/json");
            Map<Long, String> parsed = parse(json);
            if (parsed.isEmpty()) {
                throw new IOException("empty ticker list");
            }
            Files.createDirectories(cacheFile.getParent());
            Path temporary = cacheFile.resolveSibling(cacheFile.getFileName() + ".tmp");
            Files.writeString(temporary, json, StandardCharsets.UTF_8);
            Files.move(temporary, cacheFile, StandardCopyOption.REPLACE_EXISTING);
            tickers = parsed;
            loadedAt = now;
            return null;
        } catch (IOException | RuntimeException exception) {
            return "股票代码对照表下载失败：" + exception.getMessage();
        }
    }

    /** Returns null for filers without a listed ticker, such as trusts and private funds. */
    String ticker(String cik) {
        return tickers.get(Long.parseLong(cik));
    }

    private static Map<Long, String> parse(String json) {
        Map<Long, String> output = new HashMap<>();
        for (Object row : Json.map(MiniJsonParser.parse(json)).values()) {
            Map<String, Object> entry = Json.map(row);
            long cik = Json.longValue(entry.get("cik_str"), -1);
            String ticker = Json.text(entry.get("ticker"));
            // Share classes repeat a CIK; the file lists the main one first.
            if (cik > 0 && ticker != null) {
                output.putIfAbsent(cik, ticker);
            }
        }
        return output;
    }
}
