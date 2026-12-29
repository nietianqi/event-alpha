package com.eventalpha.model;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** One version of an event: the captured disclosure, its classification, and when we recorded it. */
public record EventSignal(
        String id,
        RawDisclosure raw,
        Classification classification,
        ScoreBreakdown scoreBreakdown,
        int version,
        Instant firstSeenAt,
        String firstSeenBasis,
        Instant recordedAt,
        String revisionReason,
        String contentHash
) {
    /** The event was collected live, so firstSeenAt is the real first capture time. */
    public static final String BASIS_LIVE = "live";
    /** The event came from an old snapshot file, so firstSeenAt is only the snapshot's save time. */
    public static final String BASIS_LEGACY = "legacy_snapshot";

    public Market market() {
        return raw.market();
    }

    public EventCategory category() {
        return classification.category();
    }

    public String ticker() {
        return raw.ticker();
    }

    public String companyName() {
        return raw.companyName();
    }

    public String title() {
        return raw.title();
    }

    public Instant publishedAt() {
        return raw.publishedAt();
    }

    public Map<String, Object> toMap() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", id);
        payload.put("market", Map.of(
                "code", market().code(),
                "label", market().label(),
                "source", market().source()
        ));
        payload.put("ticker", ticker());
        payload.put("companyName", companyName());
        payload.put("eventType", title());
        payload.put("eventLabel", classification.label());
        payload.put("category", Map.of("code", category().code(), "label", category().label()));
        payload.put("publishedAt", publishedAt().toString());
        payload.put("firstSeenAt", firstSeenAt.toString());
        payload.put("firstSeenBasis", firstSeenBasis);
        payload.put("version", version);
        payload.put("revisionReason", revisionReason);
        payload.put("recordedAt", recordedAt.toString());
        payload.put("contentHash", contentHash);
        payload.put("classifierVersion", classification.classifierVersion());
        payload.put("sourceName", raw.sourceName());
        payload.put("sourceUrl", raw.sourceUrl());
        payload.put("formType", raw.formType());
        payload.put("itemCodes", raw.itemCodes());
        payload.put("relatedParty", raw.relatedParty());
        payload.put("summary", raw.summary());
        payload.put("direction", Map.of(
                "code", classification.direction().code(),
                "label", classification.direction().label()
        ));
        payload.put("confidence", classification.confidence());
        payload.put("manualReview", classification.manualReview());
        payload.put("correction", classification.correction());
        payload.put("riskTags", riskTags());
        payload.put("score", scoreBreakdown.toMap());
        payload.put("timeline", timeline());
        return payload;
    }

    private List<String> riskTags() {
        List<String> tags = new ArrayList<>();
        if (classification.correction()) {
            tags.add("更正公告");
        }
        if (classification.manualReview()) {
            tags.add("待人工复核");
        }
        if (ticker().startsWith("CIK")) {
            tags.add("无匹配股票代码");
        }
        return tags;
    }

    private List<Map<String, Object>> timeline() {
        List<Map<String, Object>> items = new ArrayList<>();
        items.add(Map.of("time", publishedAt().toString(), "label", "官方发布"));
        items.add(Map.of("time", firstSeenAt.toString(), "label",
                BASIS_LIVE.equals(firstSeenBasis) ? "本平台首次采集" : "从旧快照导入（快照保存时间）"));
        if (version > 1) {
            items.add(Map.of("time", recordedAt.toString(), "label", "更新为第 " + version + " 版"));
        }
        return items;
    }
}
