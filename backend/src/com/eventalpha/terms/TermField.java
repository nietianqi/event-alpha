package com.eventalpha.terms;

import com.eventalpha.data.Json;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.Locale;

/** The deal and buyback terms that can be extracted and published. */
public enum TermField {
    CASH_PER_SHARE(TermKind.DEAL, "每股现金对价", Type.NUMBER),
    EXCHANGE_RATIO(TermKind.DEAL, "换股比例", Type.NUMBER),
    ACQUIRER_TICKER(TermKind.DEAL, "收购方代码", Type.TICKER),
    UNAFFECTED_PRICE(TermKind.DEAL, "公告前股价", Type.NUMBER),
    TENDER_EXPIRY(TermKind.DEAL, "要约截止日", Type.DATE),
    EXPECTED_CLOSE(TermKind.DEAL, "预计完成日", Type.DATE),
    OUTSIDE_DATE(TermKind.DEAL, "最终期限", Type.DATE),
    MAX_AMOUNT(TermKind.BUYBACK, "回购金额上限", Type.NUMBER),
    MAX_SHARES(TermKind.BUYBACK, "回购股数上限", Type.NUMBER),
    BUYBACK_END(TermKind.BUYBACK, "回购截止日", Type.DATE);

    enum Type { NUMBER, DATE, TICKER }

    private final TermKind kind;
    private final String label;
    private final Type type;

    TermField(TermKind kind, String label, Type type) {
        this.kind = kind;
        this.label = label;
        this.type = type;
    }

    public TermKind kind() {
        return kind;
    }

    public String label() {
        return label;
    }

    public String type() {
        return type.name().toLowerCase(Locale.ROOT);
    }

    static TermField fromCode(String code) {
        for (TermField field : values()) {
            if (field.name().equals(code)) {
                return field;
            }
        }
        throw new IllegalArgumentException("未知的条款：" + code);
    }

    /** Returns the value in its stored form, or throws when it is not usable. */
    Object parse(Object raw) {
        String text = Json.text(raw, "");
        switch (type) {
            case NUMBER -> {
                double value;
                try {
                    value = Double.parseDouble(text.replace(",", ""));
                } catch (NumberFormatException exception) {
                    throw new IllegalArgumentException(label + "需要填写数字");
                }
                if (!(value > 0) || Double.isInfinite(value)) {
                    throw new IllegalArgumentException(label + "需要大于 0");
                }
                return value;
            }
            case DATE -> {
                try {
                    return LocalDate.parse(text).toString();
                } catch (DateTimeException exception) {
                    throw new IllegalArgumentException(label + "需要写成 2027-01-31 的格式");
                }
            }
            default -> {
                String ticker = text.toUpperCase(Locale.ROOT);
                if (!ticker.matches("[A-Z0-9][A-Z0-9.\\-]{0,15}")) {
                    throw new IllegalArgumentException(label + "不是有效的股票代码");
                }
                return ticker;
            }
        }
    }
}
