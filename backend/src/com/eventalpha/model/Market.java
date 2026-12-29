package com.eventalpha.model;

import java.time.ZoneId;

public enum Market {
    US("US", "美国", "SEC EDGAR", "America/New_York"),
    JP("JP", "日本", "JPX TDnet", "Asia/Tokyo"),
    CN("CN", "中国", "沪深 / 巨潮", "Asia/Shanghai"),
    HK("HK", "香港", "HKEXnews", "Asia/Hong_Kong");

    private final String code;
    private final String label;
    private final String source;
    private final ZoneId zone;

    Market(String code, String label, String source, String zone) {
        this.code = code;
        this.label = label;
        this.source = source;
        this.zone = ZoneId.of(zone);
    }

    public String code() {
        return code;
    }

    public String label() {
        return label;
    }

    public String source() {
        return source;
    }

    public ZoneId zone() {
        return zone;
    }
}
