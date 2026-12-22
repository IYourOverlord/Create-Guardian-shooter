package com.yourname.cbcautotarget.walker.core;

import com.yourname.cbcautotarget.walker.model.WalkCommand;

public final class WalkGait {
    public interface Ground {
        double at(double x, double nearY, double z);
    }

    public interface Room {
        boolean free(V3 origin, double heading);
    }

    private static final V3 UP = new V3(0, 1, 0);
    private static final double MIN_STRIDE = 0.3;
    private static final double MAX_STRIDE = 2;
    private static final double MIN_RATE = 1;
    private static final double DEAD = 0.15;
    private static final double LIFT = 0.6;
    private static final double RETARGET_UNTIL = 0.6;
    private static final double RETARGET_SPEED = 4;
    private static final double CLIMB = 0.75;
    private static final double STUCK = 3;
    private static final double RAMP = 4;
    private static final double[] LEADS = {1, 0.5, 0};
    private static final double[][] NEAR = {{0.5, 0}, {-0.5, 0}, {0, 0.5}, {0, -0.5}, {0.5, 0.5}, {0.5, -0.5}, {-0.5, 0.5}, {-0.5, -0.5}};

    private final LegKinematics[] kin;
    private final V3[] home, foot, from, to;
    private final int[] group;
    private final double[][] q;
    private final double speed, maxStep, stride, turnRate;
    private V3 origin, ctrl = new V3(0, 0, 0);
    private double heading, phase, stuck, spin;
    private int active = -1, last = 1, urgent = -1;
    private String stop = "", cause = "";

    public WalkGait(LegKinematics[] kin, V3[] home, int[] group, V3 origin, double heading, V3[] feet, double[][] angles, double speed, double maxStep) {
        int n = kin.length;
        this.kin = kin;
        this.home = home.clone();
        this.group = group.clone();
        this.origin = origin;
        this.heading = heading;
        this.speed = speed;
        this.maxStep = maxStep;
        foot = feet.clone();
        from = feet.clone();
        to = feet.clone();
        q = angles.clone();
        double room = Double.MAX_VALUE, far = 1;
        for (int i = 0; i < n; i++) {
            double[] zero = angles[i];
            room = Math.min(room, GaitEngine.radius(kin[i], home[i], zero, 0));
            far = Math.max(far, Math.hypot(home[i].x(), home[i].z()));
        }
        stride = Math.max(MIN_STRIDE, Math.min(MAX_STRIDE, room));
        turnRate = speed / far;
    }

    public V3 origin() {
        return origin;
    }

    public double heading() {
        return heading;
    }

    public double[] angles(int i) {
        return q[i];
    }

    public V3 foot(int i) {
        return foot[i];
    }

    public V3 target(int i) {
        return swinging(i) ? to[i] : null;
    }

    public boolean swinging(int i) {
        return group[i] == active;
    }

    public String stop() {
        return stop;
    }

    public static V3 turn(V3 v, double heading) {
        return v.rotate(UP, -heading);
    }

    private static V3 local(V3 world, V3 origin, double heading) {
        return turn(world.sub(origin), -heading);
    }

    public void step(WalkCommand cmd, double dt, Ground ground, Room room) {
        V3 want = new V3(clip(cmd.vx()), 0, clip(cmd.vz())), diff = want.sub(ctrl);
        double most = RAMP * dt;
        ctrl = diff.len() <= most ? want : ctrl.add(diff.mul(most / diff.len()));
        double turn = clip(cmd.omega()), dSpin = Math.max(-most, Math.min(most, turn - spin));
        spin += dSpin;
        V3 v = ctrl.mul(speed / Math.max(1, ctrl.len()));
        double omega = spin * turnRate, fastest = 0;
        for (V3 h : home) fastest = Math.max(fastest, v.add(new V3(-h.z(), 0, h.x()).mul(omega)).len());
        if (fastest > speed) {
            v = v.mul(speed / fastest);
            omega *= speed / fastest;
            fastest = speed;
        }
        double rate = Math.max(MIN_RATE, fastest / stride);
        move(v, omega, fastest, dt, room);
        if (active < 0) start(v, omega, fastest, rate, ground);
        if (active >= 0) swing(v, omega, fastest, rate, ground, dt);
        for (int i = 0; i < kin.length; i++) q[i] = kin[i].solve(local(foot[i], origin, heading), UP, q[i]).angles();
    }

    private void move(V3 v, double omega, double fastest, double dt, Room room) {
        double[] heights = new double[kin.length];
        for (int i = 0; i < kin.length; i++) heights[i] = (swinging(i) ? to[i] : foot[i]).y() - home[i].y();
        double rise = Math.max(-CLIMB * dt, Math.min(CLIMB * dt, CarryPose.median(heights) - origin.y())) * speed;
        urgent = -1;
        double ease = 1;
        V3 lead = origin.add(turn(v, heading).mul(dt));
        double turnTo = heading + omega * dt;
        for (int i = 0; i < kin.length; i++) {
            if (swinging(i)) continue;
            double was = flat(local(foot[i], origin, heading), home[i]);
            double will = flat(local(foot[i], lead, turnTo), home[i]);
            if (will > stride && will > was + 1e-9) {
                urgent = group[i];
                ease = Math.min(ease, Math.max(0.25, 1 - (will - stride) / stride));
            }
        }
        if (ease < 1) {
            v = v.mul(ease);
            omega *= ease;
            fastest *= ease;
        }
        V3 flat = origin.add(turn(v, heading).mul(dt));
        double nose = heading + omega * dt;
        boolean moved = fits(flat.add(new V3(0, rise, 0)), nose, room);
        if (moved) {
            origin = flat.add(new V3(0, rise, 0));
            heading = nose;
        } else if (fits(flat, nose, room)) {
            moved = true;
            origin = flat;
            heading = nose;
        } else if (fits(origin.add(new V3(0, rise, 0)), heading, room)) {
            origin = origin.add(new V3(0, rise, 0));
        }
        stuck = moved || fastest == 0 ? 0 : stuck + dt;
        if (stuck == 0) stop = "";
        else if (stuck > STUCK) stop = cause;
    }

    private boolean fits(V3 at, double nose, Room room) {
        for (int i = 0; i < kin.length; i++) {
            V3 was = local(swinging(i) ? to[i] : foot[i], origin, heading);
            V3 will = local(swinging(i) ? to[i] : foot[i], at, nose);
            if (!kin[i].reaches(will, UP, q[i]) && kin[i].reaches(was, UP, q[i])) {
                if (!swinging(i)) urgent = group[i];
                cause = "нога не достаёт, шагнуть некуда";
                return false;
            }
            if (!swinging(i) && flat(will, home[i]) > stride) urgent = group[i];
        }
        if (!room.free(at, nose)) {
            cause = "преграда перед корпусом";
            return false;
        }
        return true;
    }

    private V3 spot(int i, V3 v, double omega, double fastest, double lead, Ground ground) {
        double ahead = fastest > 0 ? lead + 0.5 * stride / fastest : 0;
        for (double share : LEADS) {
            double s = ahead * share, nose = heading + omega * s;
            V3 at = origin.add(turn(v, heading + omega * s / 2).mul(s));
            V3 found = probe(i, at.add(turn(home[i], nose)), at, nose, ground);
            if (found != null) return found;
        }
        for (double[] near : NEAR) {
            V3 found = probe(i, origin.add(turn(home[i].add(new V3(near[0] * stride, 0, near[1] * stride)), heading)), origin, heading, ground);
            if (found != null) return found;
        }
        return null;
    }

    private V3 probe(int i, V3 at, V3 body, double nose, Ground ground) {
        double y = ground.at(at.x(), foot[i].y(), at.z());
        if (Double.isNaN(y) || Math.abs(y - from[i].y()) > maxStep) return null;
        V3 spot = new V3(at.x(), y, at.z());
        V3 lifted = body.add(new V3(0, y - from[i].y(), 0));
        return kin[i].reaches(local(spot, body, nose), UP, q[i]) || kin[i].reaches(local(spot, lifted, nose), UP, q[i]) ? spot : null;
    }

    private void start(V3 v, double omega, double fastest, double rate, Ground ground) {
        V3[] spots = new V3[kin.length];
        double[] need = new double[2];
        for (int i = 0; i < kin.length; i++) {
            from[i] = foot[i];
            spots[i] = spot(i, v, omega, fastest, 1 / rate, ground);
            if (spots[i] != null) need[group[i]] = Math.max(need[group[i]], spots[i].sub(foot[i]).len());
        }
        int next = urgent >= 0 && need[urgent] > DEAD ? urgent : need[1 - last] > DEAD ? 1 - last : need[last] > DEAD ? last : -1;
        if (next < 0) return;
        active = next;
        phase = 0;
        for (int i = 0; i < kin.length; i++) if (group[i] == next) to[i] = spots[i] == null ? foot[i] : spots[i];
    }

    // ponytail: the arc probes ground only under the foot itself, so a block edge lifts it but a low overhang between the spots is still passed through; upgrade path is a swept volume along the arc
    private void swing(V3 v, double omega, double fastest, double rate, Ground ground, double dt) {
        phase = Math.min(1, phase + rate * dt);
        double k = phase * phase * (3 - 2 * phase);
        for (int i = 0; i < kin.length; i++) {
            if (!swinging(i)) continue;
            if (phase < RETARGET_UNTIL) {
                V3 want = spot(i, v, omega, fastest, (1 - phase) / rate, ground);
                if (want != null) {
                    V3 d = want.sub(to[i]);
                    double len = d.len(), max = RETARGET_SPEED * dt;
                    V3 near = len > max ? to[i].add(d.mul(max / len)) : want;
                    double y = ground.at(near.x(), foot[i].y(), near.z());
                    if (!Double.isNaN(y) && Math.abs(y - from[i].y()) <= maxStep) to[i] = new V3(near.x(), y, near.z());
                }
            }
            double arc = 4 * phase * (1 - phase) * (LIFT + Math.abs(to[i].y() - from[i].y()));
            V3 at = phase >= 1 ? to[i] : from[i].add(to[i].sub(from[i]).mul(k)).add(new V3(0, arc, 0));
            double floor = ground.at(at.x(), at.y(), at.z());
            foot[i] = !Double.isNaN(floor) && floor > at.y() && floor - from[i].y() <= maxStep ? new V3(at.x(), floor, at.z()) : at;
        }
        if (phase >= 1) {
            last = active;
            active = -1;
        }
    }

    private static double flat(V3 a, V3 b) {
        return Math.hypot(a.x() - b.x(), a.z() - b.z());
    }

    private static double clip(double v) {
        return Math.max(-1, Math.min(1, v));
    }
}
