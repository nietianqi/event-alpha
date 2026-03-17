package com.eventalpha.model;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class StrategyTemplate {
    private final String id;
    private final String title;
    private final String description;
    private final List<Market> markets;
    private final String entryCondition;
    private final String invalidation;
    private final String riskPoint;
    private final int sampleSize;
    private final double averageReturn;
    private final double maxDrawdown;

    public StrategyTemplate(
            String id,
            String title,
            String description,
            List<Market> markets,
            String entryCondition,
            String invalidation,
            String riskPoint,
            int sampleSize,
            double averageReturn,
            double maxDrawdown
    ) {
        this.id = id;
        this.title = title;
        this.description = description;
        this.markets = markets;
        this.entryCondition = entryCondition;
        this.invalidation = invalidation;
        this.riskPoint = riskPoint;
        this.sampleSize = sampleSize;
        this.averageReturn = averageReturn;
        this.maxDrawdown = maxDrawdown;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", id);
        payload.put("title", title);
        payload.put("description", description);
        payload.put("markets", markets.stream().map(market -> Map.of(
                "code", market.code(),
                "label", market.label()
        )).toList());
        payload.put("entryCondition", entryCondition);
        payload.put("invalidation", invalidation);
        payload.put("riskPoint", riskPoint);
        payload.put("sampleSize", sampleSize);
        payload.put("averageReturn", averageReturn);
        payload.put("maxDrawdown", maxDrawdown);
        return payload;
    }
}
