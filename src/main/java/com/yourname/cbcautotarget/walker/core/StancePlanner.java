package com.yourname.cbcautotarget.walker.core;

import java.util.Arrays;

public final class StancePlanner {
    private static final double UP_RATE = 8;
    private static final double DOWN_RATE = 6;
    private static final double STANCE_RATE = 2;
    private static final double SETTLE = 0.5;
    private static final double START_SETTLE = 3;
    private static final double PLANE_RATE = 0.5;

    private final double maxStep;
    private final double[] held, next, off;
    private final boolean[] swing;
    private boolean wasRunning;
    private double settle = START_SETTLE;
    private double[] x, z;
    private double maxSlope, sx, sz;

    public StancePlanner(int legs, double maxStep) {
        this.maxStep = maxStep;
        held = new double[legs];
        next = new double[legs];
        off = new double[legs];
        swing = new boolean[legs];
        Arrays.fill(held, Double.NaN);
        Arrays.fill(next, Double.NaN);
    }

    public void follow(double[] x, double[] z, double maxSlope) {
        this.x = x;
        this.z = z;
        this.maxSlope = maxSlope;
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
                if (seen && (!running || Double.isNaN(held[i]))) held[i] = next[i] = ground[i];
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
            double goal = Double.isNaN(rise) ? 0 : Math.max(-maxStep, Math.min(maxStep, rise));
            double up = swing[i] ? UP_RATE : STANCE_RATE, down = swing[i] ? DOWN_RATE : STANCE_RATE;
            off[i] += Math.max(-down * dt, Math.min(up * dt, goal - off[i]));
            out[i] = off[i];
        }
        return out;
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
        double k = Math.min(1, maxSlope / Math.max(Math.hypot(gx, gz), 1e-9));
        double dx = gx * k - sx, dz = gz * k - sz;
        double step = Math.min(1, PLANE_RATE * dt / Math.max(Math.hypot(dx, dz), 1e-9));
        sx += dx * step;
        sz += dz * step;
    }

    private double mean() {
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
