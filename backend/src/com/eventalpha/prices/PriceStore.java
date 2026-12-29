package com.eventalpha.prices;

import com.eventalpha.config.AppConfig;
import com.eventalpha.model.Market;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Daily prices from CSV files that the operator exports from a licensed provider:
 * storage/prices/US/AAPL.csv and storage/prices/US/_INDEX.csv, with the columns date, open and close,
 * adjusted for splits and dividends. Nothing is shown until EVENT_ALPHA_PRICE_SOURCE names the provider,
 * because every published number needs a source.
 */
public final class PriceStore {
    public static final String INDEX = "_INDEX";

    public record Bar(LocalDate date, double open, double close) {
    }

    private record CachedSeries(long modified, long size, List<Bar> bars) {
    }

    private final Path folder;
    private final String source;
    private final Map<Path, CachedSeries> cache = new ConcurrentHashMap<>();

    public PriceStore(AppConfig config) {
        this.folder = config.storageDir().resolve("prices");
        this.source = config.get("EVENT_ALPHA_PRICE_SOURCE");
    }

    /** Provider name for display, or null when no price data is connected. */
    public String source() {
        return source;
    }

    /** Bars in date order; empty when prices are not connected, the file is missing or it is malformed. */
    public List<Bar> bars(Market market, String ticker) {
        if (source == null || !ticker.equals(INDEX) && !ticker.matches("[A-Z0-9][A-Z0-9.\\-]*")) {
            return List.of();
        }
        Path file = folder.resolve(market.code()).resolve(ticker + ".csv");
        try {
            if (!Files.isRegularFile(file)) {
                return List.of();
            }
            long modified = Files.getLastModifiedTime(file).toMillis();
            long size = Files.size(file);
            CachedSeries cached = cache.get(file);
            if (cached == null || cached.modified() != modified || cached.size() != size) {
                cached = new CachedSeries(modified, size, parse(Files.readAllLines(file, StandardCharsets.UTF_8)));
                cache.put(file, cached);
            }
            return cached.bars();
        } catch (IOException | RuntimeException exception) {
            System.err.println("[Prices] cannot read " + file + ": " + exception.getMessage());
            return List.of();
        }
    }

    public Optional<Bar> latest(Market market, String ticker) {
        List<Bar> bars = bars(market, ticker);
        return bars.isEmpty() ? Optional.empty() : Optional.of(bars.get(bars.size() - 1));
    }

    static List<Bar> parse(List<String> lines) {
        if (lines.isEmpty()) {
            return List.of();
        }
        List<String> header = Arrays.stream(lines.get(0).replace("\uFEFF", "").split(","))
                .map(name -> name.trim().toLowerCase(Locale.ROOT)).toList();
        int date = header.indexOf("date");
        int open = header.indexOf("open");
        int close = header.indexOf("close");
        if (date < 0 || open < 0 || close < 0) {
            throw new IllegalArgumentException("the first line must name the columns date, open and close");
        }
        List<Bar> bars = new ArrayList<>();
        for (String line : lines.subList(1, lines.size())) {
            if (line.isBlank()) {
                continue;
            }
            String[] cells = line.split(",");
            Bar bar = new Bar(LocalDate.parse(cells[date].trim()), Double.parseDouble(cells[open].trim()),
                    Double.parseDouble(cells[close].trim()));
            if (!(bar.open() > 0) || !(bar.close() > 0)) {
                throw new IllegalArgumentException("prices must be above zero on " + bar.date());
            }
            bars.add(bar);
        }
        bars.sort(Comparator.comparing(Bar::date));
        return List.copyOf(bars);
    }
}
