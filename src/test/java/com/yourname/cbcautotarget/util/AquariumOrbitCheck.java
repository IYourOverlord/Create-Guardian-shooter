package com.yourname.cbcautotarget.util;

public final class AquariumOrbitCheck {
    private static final double WATER = 6.2;
    private static final double[][] EXTENT = {{1.5, 0}, {-2.7, 0}, {0, 2.25}, {0, -2.25}};

    public static void main(String[] a) {
        int leaves = 0;
        for (double t = 0; t <= AquariumOrbit.PERIOD_TICKS; t += 0.25) {
            AquariumOrbit.Pose p = AquariumOrbit.at(t);
            double yaw = Math.toRadians(p.yaw()), fx = -Math.sin(yaw), fz = Math.cos(yaw);
            AquariumOrbit.Pose next = AquariumOrbit.at(t + 0.01);
            assert (next.x() - p.x()) * fx + (next.z() - p.z()) * fz > 0 : "swims backwards at " + t;
            for (double[] e : EXTENT) {
                double x = p.x() + e[0] * fx + e[1] * fz, z = p.z() + e[0] * fz - e[1] * fx;
                assert Math.abs(x) <= WATER && Math.abs(z) <= WATER : "guardian leaves the water at " + t;
            }
            if (Math.hypot(p.x(), p.z()) > AquariumOrbit.LEAF_PX - 0.01) leaves |= 1 << ((p.x() > 0 ? 1 : 0) + (p.z() > 0 ? 2 : 0));
        }
        for (int k = 0; k < 4; k++) {
            AquariumOrbit.Pose c = AquariumOrbit.at(k * AquariumOrbit.PERIOD_TICKS / 4.0);
            assert Math.hypot(c.x(), c.z()) < 1e-9 : "leaf " + k + " does not start at the centre";
        }
        assert leaves == 15 : "not four leaves: " + leaves;
        System.out.println("AquariumOrbitCheck OK");
    }
}
