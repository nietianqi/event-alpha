package com.eventalpha.research;

/**
 * Spread figures as defined in section 5.3 of the business document. Fields are null when an input is
 * missing or when the figure has no meaning.
 */
public record DealMetrics(Double gross, Double annualized, Double breakEven) {

    public static DealMetrics of(Double price, Double offer, Double breakPrice, Long days) {
        if (price == null || offer == null) {
            return new DealMetrics(null, null, null);
        }
        double gross = (offer - price) / price;
        Double annualized = days == null || days <= 0 ? null : gross * 365 / days;
        // Above the offer the market expects a higher bid, so a completion probability cannot be read off.
        Double breakEven = breakPrice == null || breakPrice >= price || price > offer
                ? null : (price - breakPrice) / (offer - breakPrice);
        return new DealMetrics(gross, annualized, breakEven);
    }
}
