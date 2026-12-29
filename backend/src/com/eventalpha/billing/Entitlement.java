package com.eventalpha.billing;

import java.time.Instant;

/**
 * @param expiresAt     end of the paid time on this plan, or null on the free plan
 * @param nextTier      plan that takes over at expiresAt; FREE when no paid time is waiting
 * @param nextExpiresAt end of the waiting plan's time, or null
 */
public record Entitlement(PlanTier tier, Instant expiresAt, PlanTier nextTier, Instant nextExpiresAt) {
    public static final Entitlement FREE = new Entitlement(PlanTier.FREE, null, PlanTier.FREE, null);
}
