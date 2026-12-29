package com.eventalpha.terms;

/** Why a deal was terminated, as far as the filing says. */
public enum DealEndReason {
    MUTUAL("双方同意终止"),
    REGULATORY("未获监管批准"),
    VOTE("股东未批准，或接受要约的股份不足"),
    HIGHER_BID("被其他报价取代"),
    CONDITIONS("条件未满足、超过期限或一方违约"),
    OTHER("其他，或公告没有说明");

    private final String label;

    DealEndReason(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    static DealEndReason fromCode(String code) {
        for (DealEndReason reason : values()) {
            if (reason.name().equals(code)) {
                return reason;
            }
        }
        throw new IllegalArgumentException("终止交易需要选择原因");
    }
}
