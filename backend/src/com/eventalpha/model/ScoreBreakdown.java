package com.eventalpha.model;

import java.util.LinkedHashMap;
import java.util.Map;

public class ScoreBreakdown {
    private final int tradability;
    private final int timeliness;
    private final int certainty;
    private final int directionClarity;
    private final int recurrence;
    private final int crowding;
    private final int riskPremium;
    private final int total;
    private final Rating rating;

    public ScoreBreakdown(
            int tradability,
            int timeliness,
            int certainty,
            int directionClarity,
            int recurrence,
            int crowding,
            int riskPremium
    ) {
        this.tradability = tradability;
        this.timeliness = timeliness;
        this.certainty = certainty;
        this.directionClarity = directionClarity;
        this.recurrence = recurrence;
        this.crowding = crowding;
        this.riskPremium = riskPremium;
        this.total = calculateTotal();
        this.rating = Rating.fromScore(total);
    }

    public int total() {
        return total;
    }

    public Rating rating() {
        return rating;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("tradability", tradability);
        payload.put("timeliness", timeliness);
        payload.put("certainty", certainty);
        payload.put("directionClarity", directionClarity);
        payload.put("recurrence", recurrence);
        payload.put("crowding", crowding);
        payload.put("riskPremium", riskPremium);
        payload.put("total", total);
        payload.put("rating", rating.code());
        payload.put("actionLabel", rating.action());
        return payload;
    }

    private int calculateTotal() {
        double weighted = tradability * 0.18
                + timeliness * 0.20
                + certainty * 0.18
                + directionClarity * 0.16
                + recurrence * 0.12
                + crowding * 0.06
                + riskPremium * 0.10;
        return (int) Math.round(weighted);
    }
}
