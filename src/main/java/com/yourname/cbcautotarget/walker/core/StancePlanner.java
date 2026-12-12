package com.yourname.cbcautotarget.walker.core;

import java.util.Arrays;

public final class StancePlanner {
    private static final double UP_RATE = 8;
    private static final double DOWN_RATE = 6;
    private static final double STANCE_RATE = 2;
    private static final double SETTLE = 0.5;
    private static final double START_SETTLE = 3;

    private final double maxStep;
    private final double[] held, next, off;
    private final boolean[] swing;
    private boolean wasRunning;
    private double settle = START_SETTLE;

    public StancePlanner(int legs, double maxStep) {
        this.maxStep = maxStep;
        held = new double[legs];
        next = new double[legs];
        off = new double[legs];
        swing = new boolean[legs];
        Arrays.fill(held, Double.NaN);
        Arrays.fill(next, Double.NaN);
    }

    // ponytail: keeps the hull level over the mean ground of the landed feet; upgrade path is a fitted support plane with hull pitch and roll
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
        double[] out = new double[off.length];
        for (int i = 0; i < off.length; i++) {
            double h = swing[i] ? (Double.isNaN(clear[i]) ? next[i] : Double.isNaN(next[i]) ? clear[i] : Math.max(next[i], clear[i])) : held[i];
            double goal = Double.isNaN(h - mean) ? 0 : Math.max(-maxStep, Math.min(maxStep, h - mean));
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
