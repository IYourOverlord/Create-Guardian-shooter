package com.yourname.cbcautotarget.util;

public class CannonAnglesCheck {

    public static void main(String[] args) {
        double[][] guns = {
                {0, 0, 1, 0, 0, -1}, {0, 0, -1, 180, 0, 1}, {1, 0, 0, 270, 0, 1},
                {-1, 0, 0, 90, 0, -1}, {0, 1, 0, 0, 1, -1}, {0, -1, 0, 0, -1, 1}};
        for (double[] g : guns) {
            int vertical = (int) g[4];
            float sign = (float) g[5];
            for (int heading = -170; heading < 180; heading += 35) {
                for (int elevation = -40; elevation <= 85; elevation += 25) {
                    float pitch = CannonAngles.swapPitch(elevation, vertical, sign);
                    double[] v = {g[0], g[1], g[2]};
                    v = g[0] != 0 ? rotateZ(v, pitch) : rotateX(v, pitch);
                    v = rotateY(rotateY(v, -heading), g[3]);
                    double h = Math.toRadians(heading), e = Math.toRadians(elevation);
                    double miss = Math.abs(v[0] + Math.sin(h) * Math.cos(e)) + Math.abs(v[1] - Math.sin(e))
                            + Math.abs(v[2] - Math.cos(h) * Math.cos(e));
                    if (miss > 1e-5) throw new AssertionError("initialYaw=" + g[3] + " y=" + g[1]
                            + " h=" + heading + " e=" + elevation + " miss=" + miss);
                    if (Math.abs(CannonAngles.swapPitch(pitch, vertical, sign) - elevation) > 1e-4) {
                        throw new AssertionError("inverse h=" + heading + " e=" + elevation);
                    }
                }
            }
        }
        System.out.println("CannonAnglesCheck OK");
    }

    private static double[] rotateX(double[] v, double deg) {
        double c = Math.cos(Math.toRadians(deg)), s = Math.sin(Math.toRadians(deg));
        return new double[]{v[0], v[1] * c - v[2] * s, v[2] * c + v[1] * s};
    }

    private static double[] rotateY(double[] v, double deg) {
        double c = Math.cos(Math.toRadians(deg)), s = Math.sin(Math.toRadians(deg));
        return new double[]{v[0] * c + v[2] * s, v[1], v[2] * c - v[0] * s};
    }

    private static double[] rotateZ(double[] v, double deg) {
        double c = Math.cos(Math.toRadians(deg)), s = Math.sin(Math.toRadians(deg));
        return new double[]{v[0] * c - v[1] * s, v[1] * c + v[0] * s, v[2]};
    }
}
