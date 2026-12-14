package com.yourname.cbcautotarget.walker.core;

public final class FootSpot {
    public static final int RAYS = 9;
    public static final double FLAT = 0.2;
    private static final double SHIFT_COST = 0.3;
    private static final double MAX_SLOPE = 0.6;
    private static final double LEVEL = 0.15;
    private static final double HIGH_GAIN = 2;
    private static final double HIGH_CAP = 0.5;

    public record Pick(int index, double height, double sx, double sz, double rough) {}

    private FootSpot() {}

    public static double dx(int i, double r) {
        return i == 0 ? 0 : r * Math.cos(Math.PI * (i - 1) / 4);
    }

    public static double dz(int i, double r) {
        return i == 0 ? 0 : r * Math.sin(Math.PI * (i - 1) / 4);
    }

    private static boolean level(Pick p) {
        return p.rough() <= FLAT && Math.hypot(p.sx(), p.sz()) <= LEVEL;
    }

    // ponytail: plane fit with the slope clamped to about 31 degrees, so a ledge reads as rough instead of as a steep slope; upgrade path is more rays at two radii
    public static Pick choose(double[] h, double r) {
        return choose(h, r, c -> true);
    }

    public static Pick choose(double[] h, double r, java.util.function.IntPredicate allowed) {
        Pick centre = null;
        Pick best = new Pick(0, Double.NaN, 0, 0, Double.NaN);
        double bestScore = Double.POSITIVE_INFINITY;
        Pick[] picks = new Pick[RAYS];
        double low = Double.POSITIVE_INFINITY;
        for (int c = 0; c < RAYS; c++) {
            int[] sole = c == 0 ? new int[]{0, 1, 2, 3, 4, 5, 6, 7, 8}
                    : Double.isNaN(h[0]) ? new int[]{c, c % 8 + 1, (c + 6) % 8 + 1}
                    : new int[]{c, c % 8 + 1, (c + 6) % 8 + 1, 0};
            double mx = 0, mz = 0, mh = 0;
            boolean seen = true;
            for (int k : sole) {
                mx += dx(k, r) / sole.length;
                mz += dz(k, r) / sole.length;
                mh += h[k] / sole.length;
                seen &= !Double.isNaN(h[k]);
            }
            if (!seen) continue;
            double sxx = 0, sxz = 0, szz = 0, sxh = 0, szh = 0;
            for (int k : sole) {
                double x = dx(k, r) - mx, z = dz(k, r) - mz, y = h[k] - mh;
                sxx += x * x;
                sxz += x * z;
                szz += z * z;
                sxh += x * y;
                szh += z * y;
            }
            double det = sxx * szz - sxz * sxz, sx = 0, sz = 0;
            if (det > 1e-12) {
                sx = (sxh * szz - szh * sxz) / det;
                sz = (szh * sxx - sxh * sxz) / det;
            }
            double m = Math.hypot(sx, sz);
            if (m > MAX_SLOPE) {
                sx *= MAX_SLOPE / m;
                sz *= MAX_SLOPE / m;
            }
            double rough = 0, top = 0;
            for (int k : sole) {
                double res = h[k] - mh - sx * (dx(k, r) - mx) - sz * (dz(k, r) - mz);
                rough = Math.max(rough, Math.abs(res));
                top = Math.max(top, res);
            }
            Pick pick = new Pick(c, mh + sx * (dx(c, r) - mx) + sz * (dz(c, r) - mz) + top, sx, sz, rough);
            picks[c] = pick;
            if (c == 0) centre = pick;
            if (level(pick)) low = Math.min(low, pick.height());
        }
        for (int c = 0; c < RAYS; c++) {
            Pick pick = picks[c];
            if (pick == null) continue;
            double score = pick.rough() + (c == 0 ? 0 : SHIFT_COST) - (level(pick) ? HIGH_GAIN * Math.min(HIGH_CAP, pick.height() - low) : 0);
            if (score < bestScore && allowed.test(c)) {
                bestScore = score;
                best = pick;
            }
        }
        return bestScore == Double.POSITIVE_INFINITY && centre != null ? centre : best;
    }
}
