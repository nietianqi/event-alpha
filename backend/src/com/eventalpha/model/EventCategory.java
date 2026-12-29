package com.eventalpha.model;

public enum EventCategory {
    M_AND_A("M_AND_A", "并购 / 要约"),
    BUYBACK("BUYBACK", "股份回购"),
    EARNINGS("EARNINGS", "财报 / 指引"),
    DIVIDEND("DIVIDEND", "分红 / 特别股息"),
    FUNDRAISING("FUNDRAISING", "再融资 / 可转债"),
    SHAREHOLDER("SHAREHOLDER", "股东变动 / 董监高"),
    REGULATORY("REGULATORY", "监管 / 诉讼 / 破产"),
    SUSPENSION("SUSPENSION", "停复牌 / 退市"),
    POLICY("POLICY", "政策 / 行业催化"),
    OTHER("OTHER", "其他公告");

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

    public static EventCategory fromCode(String code) {
        for (EventCategory category : values()) {
            if (category.code.equalsIgnoreCase(code)) {
                return category;
            }
        }
        return OTHER;
    }
}
