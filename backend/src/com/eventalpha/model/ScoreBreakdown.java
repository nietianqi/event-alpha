package com.eventalpha.model;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Event priority score. Every input comes from the disclosure itself (type, stage, deadline),
 * so there is no price, liquidity or return component until licensed market data exists.
 */
public record ScoreBreakdown(int impact, int certainty, int urgency, int directionClarity) {
    public ScoreBreakdown {
        impact = clamp(impact);
        certainty = clamp(certainty);
        urgency = clamp(urgency);
        directionClarity = clamp(directionClarity);
    }

    public int total() {
        return clamp((int) Math.round(impact * 0.45 + certainty * 0.25 + urgency * 0.20 + directionClarity * 0.10));
    }

    public Rating rating() {
        return Rating.fromScore(total());
    }

    public Map<String, Object> toMap() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("impact", impact);
        payload.put("certainty", certainty);
        payload.put("urgency", urgency);
        payload.put("directionClarity", directionClarity);
        payload.put("total", total());
        payload.put("opportunity", total());
        payload.put("rating", rating().code());
        payload.put("actionLabel", rating().action());
        return payload;
    }

    private static int clamp(int value) {
        return Math.max(0, Math.min(100, value));
    }
}
