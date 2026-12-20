package com.yourname.cbcautotarget.walker.core;

import java.util.Arrays;
import java.util.Locale;

public record RigProfile(double legShare, double margin, double[] margin3, double[] need, double shift, double tolerance) {
    // ponytail: half of the leg mass is counted as moving with the hull when the hull shifts over planted feet; upgrade path is per-link positions
    private static final double LEG_MOVES = 0.5;
    private static final double FLOOR_CAP = 0.25;

    public static RigProfile of(V3[] feet, V3 com, double bodyMass, double[] legMass, double stride) {
        int n = feet.length;
        double legs = Arrays.stream(legMass).sum(), total = bodyMass + legs, heavy = 0;
        double[] margin3 = new double[n], need = new double[n];
        Arrays.fill(margin3, Double.NaN);
        Arrays.fill(need, Double.NaN);
        double worst = 0;
        for (int i = 0; i < n; i++) {
            heavy = Math.max(heavy, legMass[i]);
            if (n < 4) continue;
            V3[] on = new V3[n - 1];
            double mx = 0, mz = 0;
            for (int k = 0, m = 0; k < n; k++)
                if (k != i) {
                    on[m++] = feet[k];
                    mx += feet[k].x() / (n - 1);
                    mz += feet[k].z() / (n - 1);
                }
            margin3[i] = PresetFitter.edge(on, on.length, com)[0];
            need[i] = Math.hypot(mx - com.x(), mz - com.z());
            worst = Math.max(worst, need[i]);
        }
        double mobile = (bodyMass + LEG_MOVES * legs) / total;
        return new RigProfile(legs / total, PresetFitter.edge(feet, n, com)[0], margin3, need, n < 4 ? Double.NaN : worst / mobile, heavy / total * stride / 2);
    }

    public double low() {
        return Arrays.stream(margin3).min().orElse(Double.NaN);
    }

    // ponytail: the floor is leg mass share times half a step, capped at half the four-foot margin; fitted to one rk1 trace where lifts at margin >= 0.46 never dropped below 0.1; upgrade path is measuring the margin drop per lift
    public double floor(double configured) {
        return Math.max(configured, Math.min(FLOOR_CAP, Math.min(tolerance, margin / 2)));
    }

    public double shiftFor(double configured, double cap) {
        return Double.isNaN(shift) ? configured : Math.max(configured, Math.min(shift, cap));
    }

    public boolean warns(double configured) {
        return shift > configured;
    }

    public String brief(double configured) {
        return String.format(Locale.ROOT, "ноги %.0f%%, на 3 стопах %.2f, сдвиг %.2f%s", legShare * 100, low(), shift, warns(configured) ? " > " + configured + "!" : "");
    }

    public String text() {
        return String.format(Locale.ROOT, "ноги %.0f%% массы, запас на %d стопах %.2f, при подъёме ноги %s, сдвиг центра до центра опоры %s, weight_shift >= %.2f, допуск >= %.2f",
                legShare * 100, margin3.length, margin, Arrays.toString(Arrays.stream(margin3).map(v -> Math.round(v * 100) / 100.0).toArray()),
                Arrays.toString(Arrays.stream(need).map(v -> Math.round(v * 100) / 100.0).toArray()), shift, tolerance);
    }
}
