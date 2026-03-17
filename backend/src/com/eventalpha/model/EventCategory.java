package com.eventalpha.model;

public enum EventCategory {
    M_AND_A("M_AND_A", "并购 / 要约"),
    BUYBACK("BUYBACK", "回购 / 资本效率"),
    EARNINGS("EARNINGS", "财报 / 指引"),
    DIVIDEND("DIVIDEND", "分红 / 特别股息"),
    FUNDRAISING("FUNDRAISING", "再融资 / 可转债"),
    SHAREHOLDER("SHAREHOLDER", "股东 / 高管动作"),
    REGULATORY("REGULATORY", "监管 / 诉讼"),
    SUSPENSION("SUSPENSION", "停复牌 / 异动"),
    POLICY("POLICY", "政策 / 行业催化");

    private final String code;
    private final String label;

    EventCategory(String code, String label) {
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
