package com.eventalpha.model;

public enum Direction {
    POSITIVE("POSITIVE", "偏多"),
    NEGATIVE("NEGATIVE", "偏空"),
    NEUTRAL("NEUTRAL", "中性");

    private final String code;
    private final String label;

    Direction(String code, String label) {
        this.code = code;
        this.label = label;
    }

    public String code() {
        return code;
    }

    public String label() {
        return label;
    }
}
