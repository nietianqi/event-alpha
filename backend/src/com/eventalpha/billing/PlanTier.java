package com.eventalpha.billing;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** The only place that defines what each plan costs and allows. The website reads prices from here too. */
public enum PlanTier {
    FREE("free", "Free", 0, 0, Duration.ofMinutes(15), 3, 3),
    PRO("pro", "Pro", 99, 799, Duration.ZERO, 24, 50),
    DESK("desk", "Desk", 999, 9990, Duration.ZERO, 60, 500);

    private final String code;
    private final String title;
    private final int monthlyCny;
    private final int yearlyCny;
    private final Duration delay;
    private final int historyMonths;
    private final int maxRules;

    PlanTier(String code, String title, int monthlyCny, int yearlyCny, Duration delay, int historyMonths, int maxRules) {
        this.code = code;
        this.title = title;
        this.monthlyCny = monthlyCny;
        this.yearlyCny = yearlyCny;
        this.delay = delay;
        this.historyMonths = historyMonths;
        this.maxRules = maxRules;
    }

    public String code() {
        return code;
    }

    public String title() {
        return title;
    }

    public int priceCny(boolean yearly) {
        return yearly ? yearlyCny : monthlyCny;
    }

    public Duration delay() {
        return delay;
    }

    public int historyMonths() {
        return historyMonths;
    }

    /** Alert rules and watchlist entries together. */
    public int maxRules() {
        return maxRules;
    }

    public boolean paid() {
        return this != FREE;
    }

    /** How long reviewed terms and their quotes stay with paid plans. */
    public Duration termsDelay() {
        return paid() ? Duration.ZERO : Duration.ofHours(72);
    }

    public static PlanTier fromCode(String code) {
        String normalized = code == null ? "" : code.trim().toLowerCase(Locale.ROOT);
        for (PlanTier tier : values()) {
            if (tier.code.equals(normalized)) {
                return tier;
            }
        }
        throw new IllegalArgumentException("套餐仅支持 free/pro/desk");
    }

    public Map<String, Object> capabilities() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("maxAlertRules", maxRules);
        payload.put("realtimeFeed", delay.isZero());
        payload.put("delayMinutes", delay.toMinutes());
        payload.put("historyMonths", historyMonths);
        payload.put("versionHistory", paid());
        payload.put("scoreBreakdown", paid());
        payload.put("instantEmail", paid());
        payload.put("csvExport", paid());
        payload.put("termsDelayHours", termsDelay().toHours());
        payload.put("breakEven", paid());
        payload.put("apiAccess", this == DESK);
        return payload;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("tier", code);
        payload.put("title", title);
        payload.put("monthlyCny", monthlyCny);
        payload.put("yearlyCny", yearlyCny);
        payload.put("capabilities", capabilities());
        return payload;
    }
}
