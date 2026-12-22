package com.yourname.cbcautotarget.walker.core;

import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public final class CarryPose {
    public record Pose(Vector3d pos, Quaterniond rot) {}

    private CarryPose() {}

    public static Pose relative(Pose hull, Pose body) {
        Quaterniond inverse = new Quaterniond(hull.rot()).conjugate();
        return new Pose(inverse.transform(new Vector3d(body.pos()).sub(hull.pos())), inverse.mul(body.rot(), new Quaterniond()));
    }

    public static Pose absolute(Pose hull, Pose rel) {
        return new Pose(hull.rot().transform(new Vector3d(rel.pos())).add(hull.pos()), hull.rot().mul(rel.rot(), new Quaterniond()));
    }

    public static Vector3d origin(Pose anchor, Vector3dc rotationPoint, Vector3dc anchorPlot) {
        return anchor.rot().transform(new Vector3d(rotationPoint).sub(anchorPlot)).add(anchor.pos());
    }

    public static Pose link(Pose rel, V3[] axes, V3[] points, double[] from, double[] to, int last) {
        Pose p = new Pose(new Vector3d(rel.pos()), new Quaterniond(rel.rot()));
        for (int j = 0; j <= last; j++) turn(p, axes[j], points[j], -from[j]);
        for (int j = last; j >= 0; j--) turn(p, axes[j], points[j], to[j]);
        return p;
    }

    private static void turn(Pose p, V3 axis, V3 point, double angle) {
        Quaterniond turn = new Quaterniond().rotationAxis(angle, axis.x(), axis.y(), axis.z());
        turn.transform(p.pos().sub(point.x(), point.y(), point.z())).add(point.x(), point.y(), point.z());
        p.rot().premul(turn);
    }

    public static double median(double[] values) {
        double[] s = values.clone();
        java.util.Arrays.sort(s);
        return (s[(s.length - 1) / 2] + s[s.length / 2]) / 2;
    }

    public static double blend(double from, double to, double min, double max, double k) {
        double delta = max - min < 2 * Math.PI - 1e-9 ? LegKinematics.clip(to, min, max) - from : LegKinematics.wrap(to - from);
        return from + delta * k;
    }
}
