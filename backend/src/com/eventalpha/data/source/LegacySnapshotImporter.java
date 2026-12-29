package com.eventalpha.data.source;

import com.eventalpha.data.Json;
import com.eventalpha.data.store.EventHistoryStore;
import com.eventalpha.model.Market;
import com.eventalpha.model.RawDisclosure;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Brings events from the old overwrite-style snapshot files into the history. The files are only read.
 * Importing again is harmless because known events are skipped.
 */
public final class LegacySnapshotImporter {
    private static final String SNAPSHOT_NAME = "event_signals.db.json";

    private LegacySnapshotImporter() {
    }

    /** The old server wrote to a different folder depending on where it was started, so both are checked. */
    public static List<Path> snapshotFiles(Path storageDir) {
        return List.of(
                storageDir.resolve(SNAPSHOT_NAME),
                storageDir.resolveSibling("backend").resolve("storage").resolve(SNAPSHOT_NAME)
        );
    }

    public static int importAll(EventHistoryStore store, List<Path> files) {
        int imported = 0;
        for (Path file : files) {
            if (!Files.exists(file)) {
                continue;
            }
            try {
                Map<String, Object> root = Json.map(MiniJsonParser.parse(Files.readString(file, StandardCharsets.UTF_8)));
                Instant savedAt = Json.instant(root.get("updatedAt"));
                if (savedAt == null) {
                    savedAt = Files.getLastModifiedTime(file).toInstant();
                }
                List<RawDisclosure> disclosures = new ArrayList<>();
                for (Map<String, Object> item : Json.maps(root.get("items"))) {
                    RawDisclosure raw = toDisclosure(item);
                    if (raw != null) {
                        disclosures.add(raw);
                    }
                }
                int added = store.importLegacy(disclosures, savedAt).size();
                imported += added;
                if (added > 0) {
                    System.out.println("[EventHistory] imported " + added + " events from " + file);
                }
            } catch (IOException | RuntimeException exception) {
                System.err.println("[EventHistory] cannot import " + file + ": " + exception.getMessage());
            }
        }
        return imported;
    }

    /** Returns null for rows that lack a publication time or a usable source link. */
    static RawDisclosure toDisclosure(Map<String, Object> item) {
        String id = Json.text(item.get("id"), "");
        String url = Json.text(item.get("sourceUrl"), "");
        String ticker = Json.text(item.get("ticker"), "");
        String company = Json.text(item.get("companyName"), "");
        String summary = Json.text(item.get("summary"), "");
        Instant publishedAt = Json.instant(item.get("publishedAt"));
        if (publishedAt == null || !url.startsWith("https://")) {
            return null;
        }
        if (id.startsWith("sec-live-")) {
            String form = Json.text(item.get("eventType"), "").replace(" filing", "");
            return SecFilings.build(form, SecFilings.cikFromUrl(url), company, "", null, summary, publishedAt, url);
        }
        if (id.startsWith("jpxtdnet-")) {
            int split = summary.lastIndexOf(" | Sector: ");
            String title = split < 0 ? summary : summary.substring(0, split);
            String sector = split < 0 ? "" : summary.substring(split + " | Sector: ".length());
            return JpxTdnetCollector.build(ticker, company, title, sector, publishedAt, url);
        }
        if (id.startsWith("cninfo-")) {
            return CninfoAnnouncementCollector.build(ticker, company, summary.replaceFirst("^CNINFO disclosure: ", ""),
                    publishedAt, url);
        }
        if (id.startsWith("hkex-")) {
            return new RawDisclosure("hkex", Market.HK, url.substring(url.lastIndexOf('/') + 1) + "|" + ticker, ticker,
                    company, summary.replaceFirst("^HKEX disclosure: ", ""), "", publishedAt, "HKEXnews", url,
                    "", List.of(), "");
        }
        return null;
    }
}
