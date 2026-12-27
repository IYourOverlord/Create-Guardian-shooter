package com.yourname.cbcautotarget.walker.core;

import com.yourname.cbcautotarget.walker.model.JointSpec;
import com.yourname.cbcautotarget.walker.model.LegSpec;
import com.yourname.cbcautotarget.walker.model.Rig;
import java.util.List;

public final class LegKinematics {
    static final double MIN_RADIUS = 0.3;
    private static final double RADIUS_STEP = 0.1;
    private static final double RADIUS_CAP = 4;
    private static final int RADIUS_DIRS = 8;
    private static final double PARALLEL = 0.99;
    private static final double MAX_SHANK_TILT = Math.toRadians(90);
    private static final double KNEE_MARGIN = 0.98;
    private static final double MAX_LEAD = Math.PI / 2;
    private static final double STILL = 1e-6;

    public enum Scheme { YAW_PITCH_PITCH, PITCH_PITCH, GENERAL }

    public record Pose(V3 tip, V3 sole, V3[] axes, V3[] points) {}

    public record Solution(double[] angles, boolean reached) {}

    public record Fit(Solution solution, int step) {}

    private static final double[][] STEPS = {{1, 1}, {0.5, 1}, {0, 1}, {0.5, 0.75}, {0.5, 0.5}, {0.5, 0.25}, {0, 0}};

    private final List<JointSpec> joints;
    private final V3 tip;
    private final V3 sole;
    private final boolean foot;
    private final Scheme scheme;

    public LegKinematics(LegSpec leg) {
        this(leg, leg.sole());
    }

    public LegKinematics(LegSpec leg, V3 soleAtScan) {
        joints = leg.joints();
        tip = leg.tip();
        sole = soleAtScan.unit();
        int n = joints.size();
        foot = n >= 3 && parallel(n - 1, n - 2) && (n > 3 || parallel(0, 1));
        scheme = detect();
    }

    public Scheme scheme() {
        return scheme;
    }

    private Scheme detect() {
        int n = joints.size() - (foot ? 1 : 0);
        if (n == 3 && !parallel(0, 1) && parallel(1, 2) && (!foot || parallel(1, 3))) return Scheme.YAW_PITCH_PITCH;
        if (n == 2 && parallel(0, 1) && (!foot || parallel(0, 2))) return Scheme.PITCH_PITCH;
        return Scheme.GENERAL;
    }

    private boolean parallel(int i, int j) {
        return Math.abs(joints.get(i).axis().dot(joints.get(j).axis())) > PARALLEL;
    }

    private int first() {
        return scheme == Scheme.YAW_PITCH_PITCH ? 1 : 0;
    }

    public V3 root(double[] q) {
        return fk(q).points()[first()];
    }

    public double reach() {
        int n = joints.size();
        int first = first();
        double len = 0;
        V3 prev = joints.get(first).point();
        for (int i = first + 1; i < n; i++) {
            len += joints.get(i).point().sub(prev).len();
            prev = joints.get(i).point();
        }
        return foot ? len : len + tip.sub(prev).len();
    }

    public Pose fk(double[] q) {
        int n = joints.size();
        V3[] axes = new V3[n], points = new V3[n];
        V3 end = tip, normal = sole;
        for (int i = 0; i < n; i++) {
            axes[i] = joints.get(i).axis();
            points[i] = joints.get(i).point();
        }
        for (int j = n - 1; j >= 0; j--) {
            V3 a = joints.get(j).axis(), p = joints.get(j).point();
            double d = q[j] - joints.get(j).zeroAngle();
            for (int i = j + 1; i < n; i++) {
                axes[i] = axes[i].rotate(a, d);
                points[i] = p.add(points[i].sub(p).rotate(a, d));
            }
            end = p.add(end.sub(p).rotate(a, d));
            normal = normal.rotate(a, d);
        }
        return new Pose(end, normal, axes, points);
    }

    public Solution solve(V3 target, V3 up, double[] current) {
        return solve(target, up, current, false);
    }

    private Solution solve(V3 target, V3 up, double[] current, boolean bend) {
        V3 g = up.unit();
        if (scheme == Scheme.GENERAL) return refine(clamp(current.clone()), target, g, false);
        return closed(target, g, current, bend, true);
    }

    // ponytail: closed form without polish or joint-limit repair, much cheaper, boundary off by the axis skew (under 1%); general legs still run the full solver
    public boolean reaches(V3 target, V3 up, double[] current) {
        return scheme == Scheme.GENERAL ? solve(target, up, current).reached() : closed(target, up.unit(), current, false, false).reached();
    }

    public Fit fit(V3 target, double hump, double off, V3 up, V3 normal, double[] current) {
        V3 lastT = null, lastG = null;
        for (int k = 0; k < STEPS.length; k++) {
            V3 t = target.sub(new V3(0, hump * (1 - STEPS[k][0]), 0)).add(up.mul(off * STEPS[k][1]));
            V3 g = k == 0 ? normal : up;
            if (t.equals(lastT) && g.equals(lastG)) continue;
            lastT = t;
            lastG = g;
            Solution s = solve(t, g, current);
            if (!s.reached() && foot && scheme != Scheme.GENERAL) s = solve(t, g, current, true);
            if (s.reached()) return new Fit(s, k);
        }
        return null;
    }

    // ponytail: a hip-yaw branch with the thigh swung over 90° from rest counts as inside out and loses to an upright one even if that one is blocked by a stop (fit() then lowers the hump); a leg whose working range needs more lead needs a per-leg limit
    private Solution closed(V3 target, V3 up, double[] current, boolean bend, boolean polish) {
        int first = scheme == Scheme.YAW_PITCH_PITCH ? 1 : 0;
        V3 axis = joints.get(first).axis();
        V3 p1 = joints.get(first).point(), p2 = joints.get(first + 1).point();
        V3 ankle = foot ? joints.get(first + 2).point() : tip;
        V3 u = p2.sub(p1).across(axis), v = ankle.sub(p2).across(axis);
        double l1 = u.len(), l2 = v.len();
        double refBend = signed(u, v, axis);
        double bendSign = refBend > 1e-3 ? 1 : -1;

        double[] yaws = {0};
        boolean yawOk = true;
        if (first == 1) {
            V3 a0 = joints.get(0).axis(), p0 = joints.get(0).point();
            V3 w = target.sub(p0);
            double alpha = w.dot(axis.across(a0));
            double beta = w.dot(a0.cross(axis));
            double c = tip.sub(p0).dot(axis) - w.dot(a0) * a0.dot(axis);
            double r = Math.hypot(alpha, beta);
            yawOk = r > 1e-9 && Math.abs(c) <= r + 1e-9;
            double mid = Math.atan2(beta, alpha);
            double half = r > 1e-9 ? Math.acos(clip(c / r, -1, 1)) : 0;
            yaws = new double[]{mid + half, mid - half};
        }

        double[] best = null;
        boolean bestReached = false, bestAllowed = false, bestUpright = false;
        double bestCost = Double.MAX_VALUE;
        for (double yaw : yaws) {
            V3 t = target, g = up;
            if (first == 1) {
                V3 a0 = joints.get(0).axis(), p0 = joints.get(0).point();
                t = p0.add(target.sub(p0).rotate(a0, -yaw));
                g = up.rotate(a0, -yaw);
            }
            double total = foot ? signed(sole, g, axis) : 0;
            if (foot && bend) total = shank(total, t.sub(p1), tip.sub(ankle), axis, l1 + l2);
            V3 wrist = foot ? t.sub(tip.sub(ankle).rotate(axis, total)) : t;
            V3 d = wrist.sub(p1).across(axis);
            double cos = (d.dot(d) - l1 * l1 - l2 * l2) / (2 * l1 * l2);
            double second = bendSign * Math.acos(clip(cos, -1, 1)) - refBend;
            double lead = signed(u.add(v.rotate(axis, second)), d, axis);

            double[] q = new double[joints.size()];
            double[] delta = {lead, second, total - lead - second};
            boolean allowed = true;
            double cost = 0;
            for (int i = 0; i < q.length; i++) {
                double s = i < first ? 1 : Math.signum(joints.get(i).axis().dot(axis));
                double raw = joints.get(i).zeroAngle() + s * (i < first ? yaw : delta[i - first]);
                double lo = joints.get(i).minAngle(), hi = joints.get(i).maxAngle();
                double rel = equivalent(i, raw);
                allowed &= rel >= lo - 1e-9 && rel <= hi + 1e-9;
                q[i] = clip(rel, lo, hi);
                cost += Math.abs(q[i] - current[i]);
            }
            boolean upright = first == 0 || Math.abs(delta[0]) <= MAX_LEAD;
            if (best == null || (upright != bestUpright ? upright : allowed != bestAllowed ? allowed : cost < bestCost)) {
                best = q;
                bestAllowed = allowed;
                bestCost = cost;
                bestUpright = upright;
                bestReached = yawOk && Math.abs(cos) <= 1 + 1e-9;
            }
        }
        if (!polish) return new Solution(best, bestAllowed && bestReached);
        if (!bestAllowed) return refine(clamp(best), target, up, bend);
        return bestReached ? refine(best, target, up, bend) : new Solution(best, false);
    }

    // ponytail: the last link leaves its scanned ground angle only when the two knee links cannot reach, at most 90 degrees, so a rigid sole may stand on its side face and the polish then ignores the sole normal; upgrade path is a real ankle motor under the foot
    private static double shank(double preferred, V3 to, V3 link, V3 axis, double reach) {
        V3 d = to.across(axis), s = link.across(axis);
        double m = d.len() * s.len(), max = reach * KNEE_MARGIN;
        if (m < 1e-9) return preferred;
        double limit = Math.acos(clip((d.dot(d) + s.dot(s) - max * max) / (2 * m), -1, 1));
        double best = signed(s, d, axis), off = wrap(preferred - best);
        double total = best + clip(off, -limit, limit);
        return preferred + clip(wrap(total - preferred), -MAX_SHANK_TILT, MAX_SHANK_TILT);
    }

    private Solution refine(double[] q, V3 target, V3 up, boolean loose) {
        int n = q.length;
        for (int iter = 0; iter < 200; iter++) {
            double weight = foot && !loose && iter < 60 ? 0.3 : 0;
            Pose pose = fk(q);
            V3 e = target.sub(pose.tip()), o = up.sub(pose.sole()).mul(weight);
            if (e.len() < 1e-9 && (weight == 0 || o.len() < 1e-9)) break;
            V3[] jp = new V3[n], jo = new V3[n];
            for (int i = 0; i < n; i++) {
                jp[i] = pose.axes()[i].cross(pose.tip().sub(pose.points()[i]));
                jo[i] = pose.axes()[i].cross(pose.sole()).mul(weight);
            }
            double[][] m = new double[n][n + 1];
            for (int i = 0; i < n; i++) {
                for (int k = 0; k < n; k++) m[i][k] = jp[i].dot(jp[k]) + jo[i].dot(jo[k]);
                m[i][i] += 0.0025;
                m[i][n] = jp[i].dot(e) + jo[i].dot(o);
            }
            double[] step = gauss(m), was = q.clone();
            for (int i = 0; i < n; i++) q[i] += clip(step[i], -0.3, 0.3);
            clamp(q);
            double moved = 0;
            for (int i = 0; i < n; i++) moved = Math.max(moved, Math.abs(wrap(q[i] - was[i])));
            if (moved < STILL) {
                if (weight == 0) break;
                iter = 59;
            }
        }
        return new Solution(q, fk(q).tip().sub(target).len() < 1e-4);
    }

    private static double[] gauss(double[][] m) {
        int n = m.length;
        for (int c = 0; c < n; c++)
            for (int r = c + 1; r < n; r++) {
                double k = m[r][c] / m[c][c];
                for (int j = c; j <= n; j++) m[r][j] -= k * m[c][j];
            }
        double[] x = new double[n];
        for (int r = n - 1; r >= 0; r--) {
            double s = m[r][n];
            for (int j = r + 1; j < n; j++) s -= m[r][j] * x[j];
            x[r] = s / m[r][r];
        }
        return x;
    }

    private double[] clamp(double[] q) {
        for (int i = 0; i < q.length; i++) {
            double lo = joints.get(i).minAngle(), hi = joints.get(i).maxAngle(), a = q[i];
            if (a < lo - Math.PI || a > hi + Math.PI) a = equivalent(i, a);
            q[i] = clip(a, lo, hi);
        }
        return q;
    }

    private double equivalent(int i, double a) {
        double lo = joints.get(i).minAngle(), hi = joints.get(i).maxAngle();
        return a - Math.round((a - (lo + hi) / 2) / (2 * Math.PI)) * 2 * Math.PI;
    }

    private static double signed(V3 from, V3 to, V3 axis) {
        V3 a = from.across(axis), b = to.across(axis);
        return Math.atan2(axis.dot(a.cross(b)), a.dot(b));
    }

    public static double wrap(double a) {
        return Math.IEEEremainder(a, 2 * Math.PI);
    }

    static double clip(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    static double[] zero(LegSpec leg) {
        double[] q = new double[leg.joints().size()];
        for (int i = 0; i < q.length; i++) q[i] = leg.joints().get(i).zeroAngle();
        return q;
    }

    static double radius(LegKinematics kin, V3 stand, double[] q0, double lift) {
        V3 up = new V3(0, 1, 0);
        double best = Double.MAX_VALUE;
        for (int d = 0; d < RADIUS_DIRS; d++) {
            double a = 2 * Math.PI * d / RADIUS_DIRS, r = 0;
            while (r < RADIUS_CAP && kin.solve(new V3(stand.x() + (r + RADIUS_STEP) * Math.cos(a), stand.y() + lift, stand.z() + (r + RADIUS_STEP) * Math.sin(a)), up, q0).reached()) r += RADIUS_STEP;
            best = Math.min(best, r);
        }
        return kin.solve(new V3(stand.x(), stand.y() + lift, stand.z()), up, q0).reached() ? best : 0;
    }

    public static String unfit(Rig rig) {
        for (LegSpec leg : rig.legs()) {
            LegKinematics kin = new LegKinematics(leg);
            double[] q = zero(leg);
            String name = leg.slot().side() + " " + leg.slot().index();
            if (!kin.solve(leg.tip(), new V3(0, 1, 0), q).reached()) return "scan pose unreachable for IK, leg " + name;
            double room = radius(kin, leg.tip(), q, 0);
            if (room < MIN_RADIUS) return "in the scan pose leg " + name + " cannot step: room " + room;
        }
        return "";
    }
}
