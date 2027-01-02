package com.yourname.cbcautotarget.util;

public final class ArcSolver {

    private static final double MIN_PITCH = Math.toRadians(-45);
    private static final double MAX_PITCH = Math.toRadians(89);

    private ArcSolver() {}

    public record Solution(double pitch, double ticks) {}

    public static Solution solve(double distance, double height, double barrel,
                                 double speed, double gravity, double drag) {
        if (gravity >= 0 || drag < 0 || drag >= 1 || speed <= 0 || distance <= 0) return null;
        double lo = MIN_PITCH, hi = MAX_PITCH;
        if (barrel > distance) lo = Math.max(lo, Math.acos(distance / barrel));
        if (lo >= hi) return null;
        for (int i = 0; i < 80; i++) {
            double m1 = lo + (hi - lo) / 3, m2 = hi - (hi - lo) / 3;
            if (miss(m1, distance, height, barrel, speed, gravity, drag)
                    < miss(m2, distance, height, barrel, speed, gravity, drag)) lo = m1;
            else hi = m2;
        }
        double peak = (lo + hi) / 2;
        if (!(miss(peak, distance, height, barrel, speed, gravity, drag) >= 0)
                || miss(MAX_PITCH, distance, height, barrel, speed, gravity, drag) > 0) return null;
        double below = peak, above = MAX_PITCH;
        for (int i = 0; i < 40; i++) {
            double mid = (below + above) / 2;
            if (miss(mid, distance, height, barrel, speed, gravity, drag) > 0) below = mid;
            else above = mid;
        }
        double pitch = below;
        double ticks = ticks(pitch, distance - barrel * Math.cos(pitch), speed, drag);
        double left = Math.pow(1 - drag, ticks);
        double verticalSpeed = drag == 0
                ? speed * Math.sin(pitch) + gravity * ticks
                : left * speed * Math.sin(pitch) + gravity * (1 - left) / drag;
        return verticalSpeed < 0 ? new Solution(pitch, ticks) : null;
    }

    public static double drift(double t, double drag) {
        return drag == 0 ? t : (1 - drag / 2) * (1 - Math.pow(1 - drag, t)) / drag;
    }

    public static double horizontalAt(double t, double pitch, double speed, double drag) {
        return speed * Math.cos(pitch) * drift(t, drag);
    }

    public static double heightAt(double t, double pitch, double speed, double gravity, double drag) {
        if (drag == 0) return speed * Math.sin(pitch) * t + gravity * t * t / 2;
        return (speed * Math.sin(pitch) - gravity / drag) * drift(t, drag) + t * gravity / drag;
    }

    private static double ticks(double pitch, double distance, double speed, double drag) {
        if (distance <= 0) return Double.NaN;
        if (drag == 0) return distance / (speed * Math.cos(pitch));
        double used = distance * drag / ((1 - drag / 2) * speed * Math.cos(pitch));
        return used >= 1 ? Double.NaN : Math.log(1 - used) / Math.log(1 - drag);
    }

    private static double miss(double pitch, double distance, double height, double barrel,
                               double speed, double gravity, double drag) {
        double ticks = ticks(pitch, distance - barrel * Math.cos(pitch), speed, drag);
        if (Double.isNaN(ticks)) return Double.NEGATIVE_INFINITY;
        return heightAt(ticks, pitch, speed, gravity, drag) - (height - barrel * Math.sin(pitch));
    }
}
