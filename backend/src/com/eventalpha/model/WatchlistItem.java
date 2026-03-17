package com.eventalpha.model;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class WatchlistItem {
    private final String id;
    private final String ticker;
    private final String companyName;
    private final Market market;
    private final String thesis;
    private final List<String> triggers;
    private final String latestEventId;
    private final int exposureScore;

    public WatchlistItem(
            String id,
            String ticker,
            String companyName,
            Market market,
            String thesis,
            List<String> triggers,
            String latestEventId,
            int exposureScore
    ) {
        this.id = id;
        this.ticker = ticker;
        this.companyName = companyName;
        this.market = market;
        this.thesis = thesis;
        this.triggers = triggers;
        this.latestEventId = latestEventId;
        this.exposureScore = exposureScore;
    }

    public String ticker() {
        return ticker;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", id);
        payload.put("ticker", ticker);
        payload.put("companyName", companyName);
        payload.put("market", Map.of("code", market.code(), "label", market.label()));
        payload.put("thesis", thesis);
        payload.put("triggers", triggers);
        payload.put("latestEventId", latestEventId);
        payload.put("exposureScore", exposureScore);
        return payload;
    }
}
