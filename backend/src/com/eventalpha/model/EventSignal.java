package com.eventalpha.model;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class EventSignal {
    private final String id;
    private final Market market;
    private final String ticker;
    private final String companyName;
    private final String eventType;
    private final EventCategory category;
    private final Instant publishedAt;
    private final String sourceName;
    private final String sourceUrl;
    private final String summary;
    private final Direction direction;
    private final double confidence;
    private final List<String> riskTags;
    private final boolean manualReview;
    private final String timeSensitivity;
    private final String tradingWindow;
    private final List<String> suitableActions;
    private final ScoreBreakdown scoreBreakdown;
    private final int winRate;
    private final int sampleSize;
    private final double averageReturnT3;
    private final double maxDrawdown;
    private final List<Map<String, Object>> timeline;
    private final List<Map<String, Object>> similarCases;
    private final Map<String, String> translations;

    public EventSignal(
            String id,
            Market market,
            String ticker,
            String companyName,
            String eventType,
            EventCategory category,
            Instant publishedAt,
            String sourceName,
            String sourceUrl,
            String summary,
            Direction direction,
            double confidence,
            List<String> riskTags,
            boolean manualReview,
            String timeSensitivity,
            String tradingWindow,
            List<String> suitableActions,
            ScoreBreakdown scoreBreakdown,
            int winRate,
            int sampleSize,
            double averageReturnT3,
            double maxDrawdown,
            List<Map<String, Object>> timeline,
            List<Map<String, Object>> similarCases,
            Map<String, String> translations
    ) {
        this.id = id;
        this.market = market;
        this.ticker = ticker;
        this.companyName = companyName;
        this.eventType = eventType;
        this.category = category;
        this.publishedAt = publishedAt;
        this.sourceName = sourceName;
        this.sourceUrl = sourceUrl;
        this.summary = summary;
        this.direction = direction;
        this.confidence = confidence;
        this.riskTags = riskTags;
        this.manualReview = manualReview;
        this.timeSensitivity = timeSensitivity;
        this.tradingWindow = tradingWindow;
        this.suitableActions = suitableActions;
        this.scoreBreakdown = scoreBreakdown;
        this.winRate = winRate;
        this.sampleSize = sampleSize;
        this.averageReturnT3 = averageReturnT3;
        this.maxDrawdown = maxDrawdown;
        this.timeline = timeline;
        this.similarCases = similarCases;
        this.translations = translations;
    }

    public String id() {
        return id;
    }

    public Market market() {
        return market;
    }

    public EventCategory category() {
        return category;
    }

    public String ticker() {
        return ticker;
    }

    public String companyName() {
        return companyName;
    }

    public String eventType() {
        return eventType;
    }

    public Instant publishedAt() {
        return publishedAt;
    }

    public ScoreBreakdown scoreBreakdown() {
        return scoreBreakdown;
    }

    public String summary() {
        return summary;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", id);
        payload.put("market", Map.of(
                "code", market.code(),
                "label", market.label(),
                "source", market.source()
        ));
        payload.put("ticker", ticker);
        payload.put("companyName", companyName);
        payload.put("eventType", eventType);
        payload.put("category", Map.of(
                "code", category.code(),
                "label", category.label()
        ));
        payload.put("publishedAt", publishedAt.toString());
        payload.put("sourceName", sourceName);
        payload.put("sourceUrl", sourceUrl);
        payload.put("summary", summary);
        payload.put("direction", Map.of(
                "code", direction.code(),
                "label", direction.label()
        ));
        payload.put("confidence", confidence);
        payload.put("riskTags", riskTags);
        payload.put("manualReview", manualReview);
        payload.put("timeSensitivity", timeSensitivity);
        payload.put("tradingWindow", tradingWindow);
        payload.put("suitableActions", suitableActions);
        payload.put("score", scoreBreakdown.toMap());
        payload.put("historical", Map.of(
                "winRate", winRate,
                "sampleSize", sampleSize,
                "averageReturnT3", averageReturnT3,
                "maxDrawdown", maxDrawdown
        ));
        payload.put("timeline", timeline);
        payload.put("similarCases", similarCases);
        payload.put("translations", translations);
        return payload;
    }
}
