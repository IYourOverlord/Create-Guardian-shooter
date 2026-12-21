package com.yourname.cbcautotarget.walker.core;

import java.util.Arrays;

public final class StancePlanner {
    private static final double UP_RATE = 8;
    private static final double DOWN_RATE = 6;
    private static final double STANCE_RATE = 2;
    private static final double SETTLE = 0.5;
    private static final double START_SETTLE = 3;
    private static final double PLANE_RATE = 0.5;
    private static final double LEVEL_GAIN = 0.5;
    private static final double LEVEL_LEAK = 0.15;
    private static final double LEVEL_CAP = 0.15;
    // ponytail: a fixed share of 2*maxStep, at most ABSORB_CAP blocks, counts as what the legs can level out; upgrade path is the real per-leg reach
    private static final double ABSORB = 0.75;
    private static final double ABSORB_CAP = 1;
    private static final double TWIST_RATE = 1;
    private static final double TWIST_LEAK = 0.1;
    private static final double TWIST_CAP = 0.4;
    private static final double TWIST_STEP = 0.3;
    private static final double GAP_MIN = -0.2;
    private static final double GAP_MAX = 0.8;
    private static final double REMEASURE = 0.15;
    private static final double REMEASURE_AFTER = 0.3;

    private final double maxStep;
    private final double[] held, next, off, twist;
    private final boolean[] swing;
    private final double[] low;
    private boolean wasRunning;
    private double settle = START_SETTLE;
    private double[] x, z;
    private double maxSlope, sx, sz, cx, cz;

    public StancePlanner(int legs, double maxStep) {
        this.maxStep = maxStep;
        held = new double[legs];
        next = new double[legs];
        off = new double[legs];
        twist = new double[legs];
        swing = new boolean[legs];
        low = new double[legs];
        Arrays.fill(held, Double.NaN);
        Arrays.fill(next, Double.NaN);
    }

    public void follow(double[] x, double[] z, double maxSlope) {
        this.x = x;
        this.z = z;
        this.maxSlope = maxSlope;
    }

    public void level(double ex, double ez, double dt) {
        double decay = 1 - Math.min(1, LEVEL_LEAK * dt);
        cx = Math.max(-LEVEL_CAP, Math.min(LEVEL_CAP, cx * decay + LEVEL_GAIN * ex * dt));
        cz = Math.max(-LEVEL_CAP, Math.min(LEVEL_CAP, cz * decay + LEVEL_GAIN * ez * dt));
    }

    public double twist(int i) {
        return twist[i];
    }

    // ponytail: a leg whose real foot lags far behind its target (stuck) keeps its twist, so the integrator cannot wind up against a leg that cannot follow; a stance foot without contact lowers by its own gap while at least three other feet touch, the rest fit over the remaining feet; increments are orthogonal to height, roll and pitch only over the feet on the ground at that moment; upgrade path is projecting the whole twist vector onto the null space of all legs
    public void twist(double[] gap, boolean[] contact, boolean[] stuck, double gain, double dt) {
        int n = off.length, m = 0, firm = 0;
        double mx = 0, mz = 0, mg = 0;
        boolean[] on = new boolean[n];
        for (int i = 0; i < n; i++) {
            twist[i] *= 1 - Math.min(1, TWIST_LEAK * dt);
            on[i] = x != null && gain > 0 && gap[i] >= GAP_MIN && gap[i] <= GAP_MAX;
            if (on[i] && contact[i]) firm++;
        }
        for (int i = 0; i < n; i++) {
            boolean hang = x != null && gain > 0 && gap[i] >= GAP_MIN && !contact[i] && firm >= 3;
            if (hang && !stuck[i]) twist[i] = Math.max(-GAP_MAX, Math.min(GAP_MAX, twist[i] + gain * TWIST_RATE * Math.max(-TWIST_STEP, Math.min(TWIST_STEP, gap[i])) * dt));
            on[i] &= !hang;
        }
        for (int i = 0; i < n; i++) {
            if (!on[i]) continue;
            m++;
            mx += x[i];
            mz += z[i];
            mg += gap[i];
        }
        if (m < 4) return;
        mx /= m;
        mz /= m;
        mg /= m;
        double xx = 0, xz = 0, zz = 0, xg = 0, zg = 0;
        for (int i = 0; i < n; i++)
            if (on[i]) {
                double a = x[i] - mx, b = z[i] - mz, h = gap[i] - mg;
                xx += a * a;
                xz += a * b;
                zz += b * b;
                xg += a * h;
                zg += b * h;
            }
        double det = xx * zz - xz * xz;
        if (det < 1e-9) return;
        double gx = (xg * zz - zg * xz) / det, gz = (zg * xx - xg * xz) / det;
        for (int i = 0; i < n; i++)
            if (on[i] && !stuck[i]) {
                double r = gap[i] - mg - gx * (x[i] - mx) - gz * (z[i] - mz);
                twist[i] = Math.max(-TWIST_CAP, Math.min(TWIST_CAP, twist[i] + gain * TWIST_RATE * Math.max(-TWIST_STEP, Math.min(TWIST_STEP, r)) * dt));
            }
    }

    public double slopeX() {
        return sx;
    }

    public double slopeZ() {
        return sz;
    }

    // ponytail: the plane is fitted to landed foot heights over the stand positions, so stepped ground tilts the hull by its average slope; upgrade path is belly probes and look-ahead
    public double[] step(boolean running, boolean[] swinging, double[] ground, double dt) {
        double[] none = new double[off.length];
        Arrays.fill(none, Double.NaN);
        return step(running, swinging, ground, none, dt);
    }

    public double[] step(boolean running, boolean[] swinging, double[] ground, double[] clear, double dt) {
        settle = Math.max(0, settle - dt);
        if (wasRunning && !running) settle = Math.max(settle, SETTLE);
        wasRunning = running;
        for (int i = 0; i < off.length; i++) {
            boolean seen = !Double.isNaN(ground[i]);
            if (swinging[i]) {
                if (seen) next[i] = ground[i];
            } else {
                if (swing[i]) held[i] = next[i];
                if (seen && (!running || Double.isNaN(held[i]) || hover(i, held[i] - ground[i], dt))) held[i] = next[i] = ground[i];
            }
            swing[i] = swinging[i];
        }
        double mean = mean();
        double mx = 0, mz = 0;
        if (x != null) {
            int n = 0;
            for (int i = 0; i < off.length; i++)
                if (!Double.isNaN(held[i])) {
                    mx += x[i];
                    mz += z[i];
                    n++;
                }
            if (n >= 3) {
                mx /= n;
                mz /= n;
                fit(mx, mz, mean, dt);
            } else {
                mx /= Math.max(1, n);
                mz /= Math.max(1, n);
            }
        }
        double[] out = new double[off.length];
        for (int i = 0; i < off.length; i++) {
            double h = swing[i] ? (Double.isNaN(clear[i]) ? next[i] : Double.isNaN(next[i]) ? clear[i] : Math.max(next[i], clear[i])) : held[i];
            double rise = h - mean - (x == null ? 0 : sx * (x[i] - mx) + sz * (z[i] - mz));
            double fix = (x == null ? 0 : cx * (x[i] - mx) + cz * (z[i] - mz)) - twist[i];
            double goal = Math.max(-maxStep, Math.min(maxStep, (Double.isNaN(rise) ? 0 : rise) + fix));
            double up = swing[i] ? UP_RATE : STANCE_RATE, down = swing[i] ? DOWN_RATE : STANCE_RATE;
            off[i] += Math.max(-down * dt, Math.min(up * dt, goal - off[i]));
            out[i] = off[i];
        }
        return out;
    }

    // ponytail: a planted foot hanging over the measured ground for REMEASURE_AFTER takes the measured height; upgrade path is a per-leg contact estimator
    private boolean hover(int i, double above, double dt) {
        low[i] = above > REMEASURE ? low[i] + dt : 0;
        if (low[i] < REMEASURE_AFTER) return false;
        low[i] = 0;
        return true;
    }

    public boolean stance(int i) {
        return !swing[i] && settle <= 0;
    }

    public boolean swinging(int i) {
        return swing[i];
    }

    private void fit(double mx, double mz, double mean, double dt) {
        double xx = 0, xz = 0, zz = 0, xh = 0, zh = 0;
        for (int i = 0; i < off.length; i++)
            if (!Double.isNaN(held[i])) {
                double a = x[i] - mx, b = z[i] - mz, h = held[i] - mean;
                xx += a * a;
                xz += a * b;
                zz += b * b;
                xh += a * h;
                zh += b * h;
            }
        double det = xx * zz - xz * xz;
        if (det < 1e-9) return;
        double gx = (xh * zz - zh * xz) / det, gz = (zh * xx - xh * xz) / det;
        double g = Math.hypot(gx, gz), low = Double.MAX_VALUE, high = -Double.MAX_VALUE;
        for (int i = 0; i < off.length; i++) {
            double at = (x[i] * gx + z[i] * gz) / Math.max(g, 1e-9);
            low = Math.min(low, at);
            high = Math.max(high, at);
        }
        double excess = g - Math.min(2 * maxStep * ABSORB, ABSORB_CAP) / Math.max(high - low, 1e-9);
        double k = Math.max(0, Math.min(maxSlope, excess)) / Math.max(g, 1e-9);
        double dx = gx * k - sx, dz = gz * k - sz;
        double step = Math.min(1, PLANE_RATE * dt / Math.max(Math.hypot(dx, dz), 1e-9));
        sx += dx * step;
        sz += dz * step;
    }

    public double mean() {
        double sum = 0;
        int n = 0;
        for (double h : held)
            if (!Double.isNaN(h)) {
                sum += h;
                n++;
            }
        return n == 0 ? Double.NaN : sum / n;
    }
}
