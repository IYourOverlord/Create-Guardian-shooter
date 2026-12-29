package com.yourname.cbcautotarget.util;

public final class AquariumOrbit {
    public static final int PERIOD_TICKS = 160;
    public static final double LEAF_PX = 4.5;

    public record Pose(double x, double z, float yaw) {}

    public static Pose at(double ticks) {
        double angle = 2.0 * Math.PI * (ticks % PERIOD_TICKS) / PERIOD_TICKS;
        double sin = Math.sin(angle), cos = Math.cos(angle);
        double r = LEAF_PX * Math.sin(2.0 * angle), dr = 2.0 * LEAF_PX * Math.cos(2.0 * angle);
        double dx = dr * cos - r * sin, dz = dr * sin + r * cos;
        return new Pose(r * cos, r * sin, (float) Math.toDegrees(Math.atan2(-dx, dz)));
    }

    private AquariumOrbit() {}
}
