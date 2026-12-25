package dev.smartmending.core;
public final class Planner {
    /** 3..11 XP per bottle (mean 7), 2 durability per XP. */
    public static final int DURABILITY_PER_BOTTLE = 14;

    /** Splits budget over pieces in proportion to weight, never exceeding need. */
    public static double[] shares(int[] need, double[] weight, double budget) {
        double[] out = new double[need.length];
        boolean[] done = new boolean[need.length];
        while (budget > 1e-9) {
            double total = 0;
            for (int i = 0; i < need.length; i++) if (!done[i] && need[i] > 0) total += weight[i];
            if (total <= 0) break;
            double spent = 0; boolean capped = false;
            for (int i = 0; i < need.length; i++) {
                if (done[i] || need[i] <= 0) continue;
                if (budget * weight[i] / total >= need[i]) { out[i] = need[i]; done[i] = true; spent += need[i]; capped = true; }
            }
            if (!capped) {
                for (int i = 0; i < need.length; i++) if (!done[i] && need[i] > 0) out[i] = budget * weight[i] / total;
                break;
            }
            budget -= spent;
        }
        return out;
    }
}
