package com.yourname.cbcautotarget.util;

public class BallisticSolverCheck {

    public static void main(String[] args) {
        double[][] shots = {{6.0, -0.025, 0.01}, {8.0, -0.05, 0.01}, {10.0, -0.05, 0.0}};
        for (double[] s : shots) {
            for (double distance : new double[]{20, 45, 90}) {
                for (double height : new double[]{-9, 0, 12}) {
                    double pitch = BallisticSolver.solvePitch(distance, height, s[0], s[1], s[2]);
                    double miss = heightAt(distance, pitch, s[0], s[1], s[2]) - height;
                    if (Math.abs(miss) > 0.5) {
                        throw new AssertionError("speed=" + s[0] + " distance=" + distance + " height=" + height + " miss=" + miss);
                    }
                }
            }
        }
        System.out.println("BallisticSolverCheck OK");
    }

    private static double heightAt(double distance, double pitch, double speed, double gravity, double drag) {
        double x = 0, y = 0, vx = speed * Math.cos(pitch), vy = speed * Math.sin(pitch);
        while (true) {
            double v = Math.hypot(vx, vy);
            double ax = -drag * v * (vx / v), ay = -drag * v * (vy / v) + gravity;
            double nx = x + vx + ax / 2, ny = y + vy + ay / 2;
            if (nx >= distance) return y + (ny - y) * (distance - x) / (nx - x);
            x = nx;
            y = ny;
            vx += ax;
            vy += ay;
        }
    }
}
