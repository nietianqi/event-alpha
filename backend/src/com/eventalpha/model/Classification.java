package com.eventalpha.model;

/**
 * @param stage how final the event is, 0-100; a completed deal is higher than one under consideration
 */
public record Classification(
        EventCategory category,
        String label,
        Direction direction,
        int impact,
        int stage,
        int urgency,
        double confidence,
        boolean manualReview,
        boolean correction,
        String classifierVersion
) {
    /** True when a newer rule set reached the same result, so no new version needs recording. */
    public boolean sameOutcome(Classification other) {
        return equals(new Classification(other.category, other.label, other.direction, other.impact, other.stage,
                other.urgency, other.confidence, other.manualReview, other.correction, classifierVersion));
    }
}
