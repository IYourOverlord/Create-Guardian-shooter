package com.yourname.cbcautotarget.walker.core;

import java.util.function.IntToDoubleFunction;

public final class FootPlan {
    public static final int HALF = 2;
    public static final int N = 2 * HALF + 1;
    public static final int CELLS = N * N;
    public static final int MID = CELLS / 2;
    public static final double FLAT = 0.2;
    private static final double MAX_SLOPE = 0.6;
    private static final double LEVEL = 0.15;
    private static final double ROUGH_COST = 3;
    private static final double SHIFT_COST = 0.2;
    private static final double PROGRESS = 0.5;
    private static final double HIGH_GAIN = 2;
    private static final double HIGH_CAP = 0.5;

    public record Pick(int index, double height, double sx, double sz, double rough, boolean found) {}

    private FootPlan() {}

    public static double dx(int c, double r) {
        return (c % N - HALF) * r / HALF;
    }

    public static double dz(int c, double r) {
        return (c / N - HALF) * r / HALF;
    }

    // ponytail: 5x5 grid with a 3x3 plane-fit patch per cell, one hull-relative climb limit and caller-supplied reach and spacing terms; upgrade path is a search over the next two footholds
    public static Pick choose(double[] h, double r, double ref, double climb, double dirX, double dirZ, IntToDoubleFunction extra) {
        double s = r / HALF;
        Pick[] picks = new Pick[CELLS];
        double low = Double.POSITIVE_INFINITY;
        for (int c = 0; c < CELLS; c++) {
            if (Double.isNaN(h[c])) continue;
            int ci = c % N, cj = c / N;
            double sx = slope(h, c, 1, ci, s), sz = slope(h, c, N, cj, s);
            double m = Math.hypot(sx, sz);
            if (m > MAX_SLOPE) {
                sx *= MAX_SLOPE / m;
                sz *= MAX_SLOPE / m;
            }
            double rough = 0, top = 0;
            boolean seen = true;
            for (int j = Math.max(0, cj - 1); j <= Math.min(N - 1, cj + 1); j++)
                for (int i = Math.max(0, ci - 1); i <= Math.min(N - 1, ci + 1); i++) {
                    double v = h[j * N + i];
                    seen &= !Double.isNaN(v);
                    double res = v - h[c] - sx * (i - ci) * s - sz * (j - cj) * s;
                    rough = Math.max(rough, Math.abs(res));
                    top = Math.max(top, res);
                }
            if (!seen) continue;
            picks[c] = new Pick(c, h[c] + Math.min(top, FLAT), sx, sz, rough, true);
            if (level(picks[c])) low = Math.min(low, picks[c].height());
        }
        Pick best = null;
        double bestCost = Double.POSITIVE_INFINITY;
        for (int c = 0; c < CELLS; c++) {
            Pick p = picks[c];
            if (p == null || !Double.isNaN(ref) && p.height() - ref > climb) continue;
            double bonus = extra.applyAsDouble(c);
            if (Double.isNaN(bonus)) continue;
            double x = dx(c, r), z = dz(c, r);
            double cost = ROUGH_COST * p.rough() + (level(p) ? -HIGH_GAIN * Math.min(HIGH_CAP, p.height() - low) : 1)
                    + SHIFT_COST * Math.hypot(x, z) / r - PROGRESS * (x * dirX + z * dirZ) / r - bonus;
            if (cost < bestCost) {
                bestCost = cost;
                best = p;
            }
        }
        if (best != null) return best;
        Pick mid = picks[MID];
        return mid != null ? new Pick(MID, mid.height(), mid.sx(), mid.sz(), mid.rough(), false) : new Pick(MID, Double.NaN, 0, 0, Double.NaN, false);
    }

    private static boolean level(Pick p) {
        return p.rough() <= FLAT && Math.hypot(p.sx(), p.sz()) <= LEVEL;
    }

    private static double slope(double[] h, int c, int stride, int idx, double s) {
        boolean lo = idx > 0 && !Double.isNaN(h[c - stride]), hi = idx < N - 1 && !Double.isNaN(h[c + stride]);
        return lo && hi ? (h[c + stride] - h[c - stride]) / (2 * s) : hi ? (h[c + stride] - h[c]) / s : lo ? (h[c] - h[c - stride]) / s : 0;
    }
}
