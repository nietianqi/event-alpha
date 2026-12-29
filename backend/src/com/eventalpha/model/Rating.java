package com.eventalpha.model;

/** Priority bands for reading order. They describe the disclosure, not what to do with the security. */
public enum Rating {
    A("A", "高优先级", 80),
    B("B", "重点关注", 70),
    C("C", "一般", 55),
    D("D", "低优先级", 0);

    /** Default alert threshold: the start of band B. */
    public static final int DEFAULT_ALERT_THRESHOLD = B.minimum;

    private final String code;
    private final String action;
    private final int minimum;

    Rating(String code, String action, int minimum) {
        this.code = code;
        this.action = action;
        this.minimum = minimum;
    }

    public String code() {
        return code;
    }

    public String action() {
        return action;
    }

    public int minimum() {
        return minimum;
    }

    public static Rating fromScore(int score) {
        for (Rating rating : values()) {
            if (score >= rating.minimum) {
                return rating;
            }
        }
        return D;
    }
}
