package com.eventalpha.model;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

public class CalendarItem {
    private final String id;
    private final String title;
    private final Market market;
    private final String ticker;
    private final LocalDate date;
    private final String kind;
    private final String importance;
    private final String status;

    public CalendarItem(
            String id,
            String title,
            Market market,
            String ticker,
            LocalDate date,
            String kind,
            String importance,
            String status
    ) {
        this.id = id;
        this.title = title;
        this.market = market;
        this.ticker = ticker;
        this.date = date;
        this.kind = kind;
        this.importance = importance;
        this.status = status;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", id);
        payload.put("title", title);
        payload.put("market", Map.of("code", market.code(), "label", market.label()));
        payload.put("ticker", ticker);
        payload.put("date", date.toString());
        payload.put("kind", kind);
        payload.put("importance", importance);
        payload.put("status", status);
        return payload;
    }
}
