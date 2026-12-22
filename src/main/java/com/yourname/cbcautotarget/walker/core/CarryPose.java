package com.yourname.cbcautotarget.walker.core;

import java.util.ArrayList;
import java.util.List;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public final class CarryPose {
    public record Pose(Vector3d pos, Quaterniond rot) {}

    public record Key(Vector3d offset, double angle, double time) {}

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

    // ponytail: block faces are axis aligned, so the approach is snapped to them; diagonal staircase walls need a real surface normal
    public static Vector3d cardinal(Vector3dc v) {
        return Math.abs(v.x()) > Math.abs(v.z()) ? new Vector3d(Math.signum(v.x()), 0, 0) : new Vector3d(0, 0, Math.signum(v.z()));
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

    public static List<Key> path(Vector3dc forward, double distance, double wall, double front, double back, double below, double speed, double turn) {
        List<Key> keys = new ArrayList<>();
        keys.add(new Key(new Vector3d(), 0, 0));
        if (Double.isNaN(wall)) {
            add(keys, forward, distance, 0, 0, speed, turn);
            return keys;
        }
        double radius = Math.hypot(Math.max(front, back), below);
        double rise = Math.max(0, radius - below) + 0.5;
        double near = wall - radius - 0.5;
        double along = Math.max(0, Math.min(distance, near));
        add(keys, forward, along, 0, 0, speed, turn);
        add(keys, forward, along, rise, 0, speed, turn);
        add(keys, forward, near, rise, 0, speed, turn);
        add(keys, forward, near, rise, Math.PI / 2, speed, turn);
        add(keys, forward, wall - below, rise, Math.PI / 2, speed, turn);
        return keys;
    }

    private static void add(List<Key> keys, Vector3dc forward, double along, double rise, double angle, double speed, double turn) {
        Key last = keys.get(keys.size() - 1);
        Vector3d offset = new Vector3d(forward).mul(along).add(0, rise, 0);
        double time = Math.max(offset.distance(last.offset()) / speed, Math.abs(angle - last.angle()) / turn);
        keys.add(new Key(offset, angle, last.time() + time));
    }

    public static Pose sample(Pose start, Vector3dc forward, List<Key> keys, double t) {
        int i = 1;
        while (i < keys.size() - 1 && keys.get(i).time() < t) i++;
        Key a = keys.get(i - 1), b = keys.get(i);
        double span = b.time() - a.time();
        double k = span <= 0 ? 1 : Math.max(0, Math.min(1, (t - a.time()) / span));
        Vector3d axis = new Vector3d(forward).cross(0, 1, 0).normalize();
        Quaterniondc turn = new Quaterniond().rotationAxis(a.angle() + (b.angle() - a.angle()) * k, axis.x, axis.y, axis.z);
        return new Pose(new Vector3d(a.offset()).lerp(b.offset(), k).add(start.pos()), turn.mul(start.rot(), new Quaterniond()));
    }
}
