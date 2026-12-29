package com.eventalpha.research;

public final class Proportion {
    private static final double Z95 = 1.959964;

    private Proportion() {
    }

    /** 95% Wilson interval, which stays sensible for small samples and for rates near 0 or 1. */
    public static double[] wilson95(long successes, long total) {
        double rate = (double) successes / total;
        double z2 = Z95 * Z95;
        double centre = (rate + z2 / (2 * total)) / (1 + z2 / total);
        double half = Z95 / (1 + z2 / total) * Math.sqrt(rate * (1 - rate) / total + z2 / (4.0 * total * total));
        return new double[]{Math.max(0, centre - half), Math.min(1, centre + half)};
    }
}
