package com.eventalpha.terms;

/** Where a deal stands according to its filings. A reviewer confirms every change. */
public enum DealStatus {
    ANNOUNCED("已宣布"),
    APPROVAL("等待审批 / 投票"),
    CLOSING("等待交割"),
    COMPLETED("已完成"),
    TERMINATED("已终止");

    private final String label;

    DealStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public boolean ended() {
        return this == COMPLETED || this == TERMINATED;
    }

    static DealStatus fromCode(String code) {
        for (DealStatus status : values()) {
            if (status.name().equals(code)) {
                return status;
            }
        }
        throw new IllegalArgumentException("未知的交易状态：" + code);
    }
}
