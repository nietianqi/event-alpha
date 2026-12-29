package com.eventalpha.billing;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Lays paid orders on one timeline. Only one order runs at a time: the highest plan first, and a lower plan
 * keeps its unused time until the higher one ends. No day that was paid for is used up by another plan.
 */
final class PaidTime {
    /** @param closedAt when the order was fully refunded, or null */
    record Purchase(String orderId, PlanTier tier, int months, Instant paidAt, Instant closedAt) {
    }

    record Segment(String orderId, PlanTier tier, Instant start, Instant end) {
    }

    private record Change(Instant at, Purchase purchase, boolean refund) {
    }

    /** @param left unused time of an interrupted order; null when it has not started and runs whole calendar months */
    private record Waiting(Purchase purchase, Duration left) {
    }

    private final Map<PlanTier, Deque<Waiting>> waiting = new EnumMap<>(PlanTier.class);
    private final List<Segment> segments = new ArrayList<>();
    private Purchase running;
    private Instant runningSince;
    private Instant runningUntil;

    private PaidTime() {
    }

    static List<Segment> schedule(List<Purchase> purchases) {
        List<Change> changes = new ArrayList<>();
        for (Purchase purchase : purchases) {
            if (purchase.closedAt() == null || purchase.closedAt().isAfter(purchase.paidAt())) {
                changes.add(new Change(purchase.paidAt(), purchase, false));
                if (purchase.closedAt() != null) {
                    changes.add(new Change(purchase.closedAt(), purchase, true));
                }
            }
        }
        changes.sort(Comparator.comparing(Change::at));
        PaidTime time = new PaidTime();
        for (Change change : changes) {
            time.finishUntil(change.at());
            if (change.refund()) {
                time.close(change.purchase(), change.at());
            } else {
                time.add(change.purchase(), change.at());
            }
        }
        time.finishUntil(Instant.MAX);
        return time.segments;
    }

    private void add(Purchase purchase, Instant at) {
        Deque<Waiting> queue = waiting.computeIfAbsent(purchase.tier(), tier -> new ArrayDeque<>());
        if (running != null && purchase.tier().compareTo(running.tier()) > 0) {
            Purchase paused = running;
            Duration left = Duration.between(at, runningUntil);
            stop(at);
            waiting.computeIfAbsent(paused.tier(), tier -> new ArrayDeque<>()).addFirst(new Waiting(paused, left));
        }
        queue.addLast(new Waiting(purchase, null));
        if (running == null) {
            startNext(at);
        }
    }

    private void close(Purchase purchase, Instant at) {
        waiting.values().forEach(queue -> queue.removeIf(item -> item.purchase().equals(purchase)));
        if (purchase.equals(running)) {
            stop(at);
            startNext(at);
        }
    }

    private void finishUntil(Instant limit) {
        while (running != null && !runningUntil.isAfter(limit)) {
            Instant end = runningUntil;
            stop(end);
            startNext(end);
        }
    }

    private void stop(Instant at) {
        if (at.isAfter(runningSince)) {
            segments.add(new Segment(running.orderId(), running.tier(), runningSince, at));
        }
        running = null;
    }

    private void startNext(Instant at) {
        PlanTier highest = waiting.entrySet().stream().filter(entry -> !entry.getValue().isEmpty())
                .map(Map.Entry::getKey).max(Comparator.naturalOrder()).orElse(null);
        if (highest == null) {
            return;
        }
        Waiting next = waiting.get(highest).removeFirst();
        running = next.purchase();
        runningSince = at;
        runningUntil = next.left() != null ? at.plus(next.left())
                : at.atZone(ZoneOffset.UTC).plusMonths(running.months()).toInstant();
    }
}
