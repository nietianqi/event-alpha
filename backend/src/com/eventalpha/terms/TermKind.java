package com.eventalpha.terms;

/** DEAL means that the filing company is the one being acquired. */
public enum TermKind {
    DEAL("并购 / 要约"),
    BUYBACK("股份回购");

    private final String label;

    TermKind(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static TermKind fromCode(String code) {
        for (TermKind kind : values()) {
            if (kind.name().equals(code)) {
                return kind;
            }
        }
        throw new IllegalArgumentException("请选择条款类型");
    }
}
