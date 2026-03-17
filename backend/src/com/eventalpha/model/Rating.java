package com.eventalpha.model;

public enum Rating {
    A("A", "可立即跟踪"),
    B("B", "等待确认"),
    C("C", "继续观察"),
    D("D", "优先回避");

    private final String code;
    private final String action;

    Rating(String code, String action) {
        this.code = code;
        this.action = action;
    }

    public String code() {
        return code;
    }

    public String action() {
        return action;
    }

    public static Rating fromScore(int score) {
        if (score >= 85) {
            return A;
        }
        if (score >= 72) {
            return B;
        }
        if (score >= 60) {
            return C;
        }
        return D;
    }
}
