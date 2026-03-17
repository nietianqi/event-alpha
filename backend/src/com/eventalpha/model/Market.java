package com.eventalpha.model;

public enum Market {
    US("US", "美国", "SEC EDGAR"),
    JP("JP", "日本", "JPX TDnet"),
    CN("CN", "中国", "沪深 / 巨潮"),
    HK("HK", "香港", "HKEXnews");

    private final String code;
    private final String label;
    private final String source;

    Market(String code, String label, String source) {
        this.code = code;
        this.label = label;
        this.source = source;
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
}
