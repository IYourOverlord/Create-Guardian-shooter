package com.yourname.cbcautotarget.walker.core;

public final class BellyLift {
    private static final double UP = 1.5;
    private static final double DOWN = 0.5;

    private final double margin, max;
    private double lift;

    public BellyLift(double margin, double max) {
        this.margin = margin;
        this.max = max;
    }

    public double margin() {
        return margin;
    }

    public double step(double clearance, double dt) {
        lift = Math.max(0, Math.min(max, lift + Math.max(-DOWN, Math.min(UP, margin - clearance)) * dt));
        return lift;
    }
}
