package com.yourname.cbcautotarget.util;

public final class AquariumOrbitCheck {
    public static void main(String[] a) {
        for (double t = 0; t <= AquariumOrbit.PERIOD_TICKS; t += 0.25) {
            AquariumOrbit.Pose p = AquariumOrbit.at(t);
            assert Math.abs(Math.hypot(p.x(), p.z()) - AquariumOrbit.RADIUS_PX) < 1e-9 : "radius changed at " + t;
            double yaw = Math.toRadians(p.yaw()), fx = -Math.sin(yaw), fz = Math.cos(yaw);
            AquariumOrbit.Pose next = AquariumOrbit.at(t + 0.01);
            assert (next.x() - p.x()) * fx + (next.z() - p.z()) * fz > 0 : "swims backwards at " + t;
            for (int sx = -3; sx <= 3; sx += 6)
                for (int sz = -3; sz <= 3; sz += 6) {
                    double x = p.x() + sx * fz + sz * fx, z = p.z() - sx * fx + sz * fz;
                    assert Math.abs(x) <= 7.2 && Math.abs(z) <= 7.2 : "body leaves the glass at " + t;
                }
        }
        System.out.println("AquariumOrbitCheck OK");
    }
}
