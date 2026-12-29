package com.yourname.cbcautotarget.util;

public final class AquariumOrbit {
    public static final int PERIOD_TICKS = 80;
    public static final double RADIUS_PX = 2.5;

    public record Pose(double x, double z, float yaw) {}

    public static Pose at(double ticks) {
        double angle = 2.0 * Math.PI * (ticks % PERIOD_TICKS) / PERIOD_TICKS;
        return new Pose(Math.cos(angle) * RADIUS_PX, Math.sin(angle) * RADIUS_PX, (float) Math.toDegrees(angle));
    }

    private AquariumOrbit() {}
}
