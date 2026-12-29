package com.eventalpha.model;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A research checklist. Performance figures stay out until they are computed from recorded events. */
public record StrategyTemplate(
        String id,
        String title,
        String description,
        List<Market> markets,
        String entryCondition,
        String invalidation,
        String riskPoint
) {
    public Map<String, Object> toMap() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", id);
        payload.put("title", title);
        payload.put("description", description);
        payload.put("markets", markets.stream()
                .map(market -> Map.of("code", market.code(), "label", market.label()))
                .toList());
        payload.put("entryCondition", entryCondition);
        payload.put("invalidation", invalidation);
        payload.put("riskPoint", riskPoint);
        return payload;
    }
}
