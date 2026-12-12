package com.yourname.cbcautotarget.walker.core;

public final class HullAssist {
    private static final double STIFFNESS = 8;
    private static final double DAMPING = 5;
    private static final double DEAD = Math.toRadians(5);
    private static final double GIVE_UP = Math.toRadians(60);
    private static final V3 UP = new V3(0, 1, 0);

    private HullAssist() {}

    public static V3 spin(V3 hullUp, V3 omega, double max, double dt) {
        return spin(hullUp, omega, max, GIVE_UP, dt);
    }

    public static V3 spin(V3 hullUp, V3 omega, double max, double giveUp, double dt) {
        double tilt = Math.acos(Math.max(-1, Math.min(1, hullUp.y())));
        if (tilt <= DEAD || tilt > giveUp) return new V3(0, 0, 0);
        V3 a = hullUp.cross(UP).unit().mul(STIFFNESS * (tilt - DEAD)).sub(new V3(omega.x(), 0, omega.z()).mul(DAMPING));
        return a.mul(Math.min(1, max / Math.max(a.len(), 1e-9)) * dt);
    }
}
