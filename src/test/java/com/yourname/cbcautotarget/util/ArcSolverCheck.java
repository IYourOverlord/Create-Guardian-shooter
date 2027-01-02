package com.yourname.cbcautotarget.util;

public class ArcSolverCheck {

    private static final double G = -0.05, K = 0.01;

    public static void main(String[] args) {
        int solved = 0;
        for (double drag : new double[]{K, 0}) {
            for (double speed : new double[]{2, 4, 6, 8}) {
                formulasMatchSimulation(speed, drag);
                for (double barrel : new double[]{0, 8}) {
                    for (double distance : new double[]{20, 50, 100, 200}) {
                        for (double height : new double[]{-9, 0, 12}) {
                            ArcSolver.Solution s = ArcSolver.solve(distance, height, barrel, speed, G, drag);
                            if (s == null) continue;
                            verify(s, distance, height, barrel, speed, drag);
                            solved++;
                        }
                    }
                }
            }
        }
        check(solved > 80, "too few solutions: " + solved);
        check(ArcSolver.solve(100, 0, 0, 2, G, K) == null, "too far");
        check(ArcSolver.solve(2000, 0, 0, 8, G, K) == null, "far beyond");
        check(ArcSolver.solve(5, 0, 0, 8, G, K) == null, "too close");
        ArcSolver.Solution longBarrel = ArcSolver.solve(20, 0, 32, 2, G, K);
        check(longBarrel != null, "long barrel");
        verify(longBarrel, 20, 0, 32, 2, K);
        System.out.println("ArcSolverCheck OK");
    }

    private static void formulasMatchSimulation(double speed, double drag) {
        double pitch = Math.toRadians(70);
        double x = 0, y = 0, vx = speed * Math.cos(pitch), vy = speed * Math.sin(pitch);
        for (int t = 1; t <= 150; t++) {
            double ax = -drag * vx, ay = -drag * vy + G;
            x += vx + ax / 2;
            y += vy + ay / 2;
            vx += ax;
            vy += ay;
            check(Math.abs(x - ArcSolver.horizontalAt(t, pitch, speed, drag)) < 1e-6, "H t=" + t);
            check(Math.abs(y - ArcSolver.heightAt(t, pitch, speed, G, drag)) < 1e-6, "Y t=" + t);
        }
    }

    private static void verify(ArcSolver.Solution s, double distance, double height, double barrel,
                               double speed, double drag) {
        double pitch = s.pitch(), t = s.ticks();
        double x = barrel * Math.cos(pitch) + ArcSolver.horizontalAt(t, pitch, speed, drag);
        double y = barrel * Math.sin(pitch) + ArcSolver.heightAt(t, pitch, speed, G, drag);
        check(Math.abs(x - distance) < 1e-6 && Math.abs(y - height) < 1e-6,
                "miss speed=" + speed + " d=" + distance + " x=" + x + " y=" + y);
        check(ArcSolver.heightAt(t, pitch, speed, G, drag) < ArcSolver.heightAt(t - 0.1, pitch, speed, G, drag),
                "not descending");
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
