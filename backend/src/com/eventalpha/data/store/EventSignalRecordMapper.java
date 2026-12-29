package com.eventalpha.data.store;

import com.eventalpha.data.Json;
import com.eventalpha.model.Classification;
import com.eventalpha.model.Direction;
import com.eventalpha.model.EventCategory;
import com.eventalpha.model.EventSignal;
import com.eventalpha.model.Market;
import com.eventalpha.model.RawDisclosure;
import com.eventalpha.model.ScoreBreakdown;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Converts event versions to and from the compact records kept in the history file. */
public final class EventSignalRecordMapper {
    private EventSignalRecordMapper() {
    }

    public static Map<String, Object> toRecord(EventSignal event) {
        RawDisclosure raw = event.raw();
        Map<String, Object> source = new LinkedHashMap<>();
        source.put("collector", raw.collector());
        source.put("market", raw.market().code());
        source.put("naturalKey", raw.naturalKey());
        source.put("ticker", raw.ticker());
        source.put("companyName", raw.companyName());
        source.put("title", raw.title());
        source.put("summary", raw.summary());
        source.put("publishedAt", raw.publishedAt().toString());
        source.put("sourceName", raw.sourceName());
        source.put("sourceUrl", raw.sourceUrl());
        source.put("formType", raw.formType());
        source.put("itemCodes", raw.itemCodes());
        source.put("relatedParty", raw.relatedParty());

        Classification classification = event.classification();
        Map<String, Object> derived = new LinkedHashMap<>();
        derived.put("category", classification.category().code());
        derived.put("label", classification.label());
        derived.put("direction", classification.direction().code());
        derived.put("impact", classification.impact());
        derived.put("stage", classification.stage());
        derived.put("urgency", classification.urgency());
        derived.put("confidence", classification.confidence());
        derived.put("manualReview", classification.manualReview());
        derived.put("correction", classification.correction());

        ScoreBreakdown score = event.scoreBreakdown();
        Map<String, Object> record = new LinkedHashMap<>();
        record.put("id", event.id());
        record.put("version", event.version());
        record.put("firstSeenAt", event.firstSeenAt().toString());
        record.put("firstSeenBasis", event.firstSeenBasis());
        record.put("recordedAt", event.recordedAt().toString());
        record.put("revisionReason", event.revisionReason());
        record.put("contentHash", event.contentHash());
        record.put("classifierVersion", classification.classifierVersion());
        record.put("source", source);
        record.put("derived", derived);
        record.put("score", List.of(score.impact(), score.certainty(), score.urgency(), score.directionClarity()));
        return record;
    }

    public static EventSignal fromRecord(Map<String, Object> record) {
        Map<String, Object> source = Json.map(record.get("source"));
        Map<String, Object> derived = Json.map(record.get("derived"));
        List<?> score = record.get("score") instanceof List<?> list ? list : List.of();
        String id = Json.text(record.get("id"));
        if (id == null || score.size() != 4 || Json.instant(record.get("recordedAt")) == null
                || Json.instant(record.get("firstSeenAt")) == null) {
            throw new IllegalArgumentException("Incomplete event record");
        }
        RawDisclosure raw = new RawDisclosure(
                Json.text(source.get("collector"), ""),
                Market.valueOf(Json.text(source.get("market"), "")),
                Json.text(source.get("naturalKey")),
                Json.text(source.get("ticker")),
                Json.text(source.get("companyName")),
                Json.text(source.get("title")),
                Json.text(source.get("summary")),
                Json.instant(source.get("publishedAt")),
                Json.text(source.get("sourceName"), ""),
                Json.text(source.get("sourceUrl"), ""),
                Json.text(source.get("formType")),
                Json.strings(source.get("itemCodes")),
                Json.text(source.get("relatedParty"))
        );
        Classification classification = new Classification(
                EventCategory.fromCode(Json.text(derived.get("category"))),
                Json.text(derived.get("label"), "其他公告"),
                Direction.valueOf(Json.text(derived.get("direction"), "NEUTRAL")),
                Json.integer(derived.get("impact"), 0),
                Json.integer(derived.get("stage"), 0),
                Json.integer(derived.get("urgency"), 0),
                Json.decimal(derived.get("confidence"), 0),
                Json.bool(derived.get("manualReview"), true),
                Json.bool(derived.get("correction"), false),
                Json.text(record.get("classifierVersion"), "")
        );
        return new EventSignal(
                id,
                raw,
                classification,
                new ScoreBreakdown(Json.integer(score.get(0), 0), Json.integer(score.get(1), 0),
                        Json.integer(score.get(2), 0), Json.integer(score.get(3), 0)),
                Json.integer(record.get("version"), 1),
                Json.instant(record.get("firstSeenAt")),
                Json.text(record.get("firstSeenBasis"), EventSignal.BASIS_LIVE),
                Json.instant(record.get("recordedAt")),
                Json.text(record.get("revisionReason"), "first_seen"),
                Json.text(record.get("contentHash"), "")
        );
    }
}
