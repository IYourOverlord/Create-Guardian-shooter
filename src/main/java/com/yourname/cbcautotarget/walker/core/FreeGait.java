package com.yourname.cbcautotarget.walker.core;

import com.yourname.cbcautotarget.walker.model.LegSpec;
import com.yourname.cbcautotarget.walker.model.PresetDef;
import com.yourname.cbcautotarget.walker.model.Rig;
import com.yourname.cbcautotarget.walker.model.WalkCommand;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class FreeGait extends GaitEngine {
    public static final String NAME = "free";
    public static final int MIN_LEGS = 4;
    private static final double MIN_ERROR = 0.25;
    private static final double ANTICIPATE = 0.6;
    private static final double LOOSE_ERROR = 10;
    private static final double TILT_LIFT_COS = Math.cos(Math.toRadians(10));
    private static final double TILT_ALIGNED = 18;
    private static final double FORCE_AFTER = 2;
    private static final double SAME_ERROR = 0.8;
    private static final double DIAG_BONUS = 0.35;
    private static final double END_SWITCH_BONUS = 0.1;
    private static final double SAME_END_PENALTY = 0.35;
    private static final double SAME_LEG_PENALTY = 0.6;
    private static final double MARGIN_WEIGHT = 0.25;
    private static final double LOOSE_AFTER = 0.4;
    private static final double REST_ERROR = 0.05;
    private static final double[] DROPS = {0, 0.5};
    private static final double MIN_SWING = 1.6;
    private static final double SWING_FULL_LEN = 1.0;
    private static final double SWING_SHORT = 1.0;
    private static final double FREE_LIFT_CAP = 1.15;
    private static final double RISE = 0.3;
    private static final double FALL = 0.3;
    private static final double LAG_OK = 0.5;
    private static final double LAG_STOP = 1.4;
    private static final double MIN_TRACK = 0.1;
    private static final double SWING_MAX = 2.4;
    private static final double SWING_RECOVER = 1.0;
    private static final double HOME_CAP = 2;
    private static final double HOME_STEP = 0.2;
    private static final double HOME_CLEAR = 1.2;
    private static final double HOME_NEED = 0.6;
    private static final double HOME_PULL = 0.05;
    private static final int HOME_DIRS = 8;
    private static final double SPAN_KEEP = 0.8;
    private static final double HOME_SEARCH = 1.6;

    private final double[] stood = new double[legs.length];
    private final double[] airTime = new double[legs.length];
    private final boolean[] spent = new boolean[legs.length];
    private final V3[] supportBuf = new V3[legs.length];
    private final V3[] real = new V3[legs.length];
    private final int maxAir = Math.max(1, (legs.length - 1) / 2);
    private final double swingT = Math.max(swingSec, MIN_SWING);
    private final double[][] home;
    private final double cx, cz;
    private boolean walking;
    private int preShift = -1, lastLift = -1;

    private FreeGait(GaitEngine base, double[][] home, List<Leg> list) {
        super(base.c, list);
        tall = base.tall;
        this.home = home;
        double sx = 0, sz = 0;
        for (Leg l : legs) {
            sx += l.stand().x() / legs.length;
            sz += l.stand().z() / legs.length;
        }
        cx = sx;
        cz = sz;
    }

    public static FreeGait of(Rig rig, PresetDef p, double speed) {
        GaitEngine base = GaitEngine.of(rig, p, speed, false);
        int n = base.legs.length;
        double[][] home = new double[n][];
        List<Leg> list = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Leg l = base.legs[i];
            LegSpec spec = rig.legs().get(i);
            LegKinematics kin = new LegKinematics(spec);
            double[] q0 = zero(spec);
            home[i] = home(kin, l.stand(), q0, base.c.lift());
            V3 at = new V3(l.stand().x() + home[i][0], l.stand().y(), l.stand().z() + home[i][1]);
            double[] low = span(kin, at, q0, -DROPS[DROPS.length - 1] / 2), sp = low.clone();
            boolean homed = home[i][0] != 0 || home[i][1] != 0;
            for (int d = 0; d < sp.length && !homed; d++) sp[d] = low[d] < SPAN_KEEP * l.span()[d] ? low[d] : l.span()[d];
            list.add(new Leg(l.stand(), l.center(), l.reach(), l.phase(), sp, l.ext()));
        }
        return new FreeGait(base, home, list);
    }

    public void measure(int i, V3 foot) {
        real[i] = foot;
    }

    private boolean balanced(int without) {
        V3[] on = new V3[legs.length];
        int n = 0;
        for (int i = 0; i < legs.length; i++) {
            if (i == without || st[i].started || grounded != null && !grounded[i]) continue;
            if (real[i] == null) return true;
            on[n++] = real[i];
        }
        V3[] used = Arrays.copyOf(on, n);
        V3 at = weight(used);
        return at == null || PresetFitter.edge(used, n, at)[0] >= 0;
    }

    public void start(int i, V3 foot) {
        st[i].px = foot.x() - legs[i].stand().x();
        st[i].pz = foot.z() - legs[i].stand().z();
    }

    private static double clearance(LegKinematics kin, V3 stand, double[] q0, double lift, double x, double z) {
        double best = HOME_CLEAR;
        for (int d = 0; d < HOME_DIRS; d++) {
            double a = 2 * Math.PI * d / HOME_DIRS, r = 0;
            while (r < best && stance(kin, stand, q0, x + (r + RADIUS_STEP) * Math.cos(a), z + (r + RADIUS_STEP) * Math.sin(a))) r += RADIUS_STEP;
            best = Math.min(best, r);
            if (best <= 0) break;
        }
        return stance(kin, stand, q0, x, z) && kin.reaches(new V3(stand.x() + x, stand.y() + lift, stand.z() + z), new V3(0, 1, 0), q0) ? best : 0;
    }

    private static boolean stance(LegKinematics kin, V3 stand, double[] q0, double x, double z) {
        for (double drop : DROPS)
            if (!kin.reaches(new V3(stand.x() + x, stand.y() - drop, stand.z() + z), new V3(0, 1, 0), q0)) return false;
        return true;
    }

    // ponytail: grid search of the point with the widest ground-level reach around it; upgrade path is the real reach polygon from the foot probe
    static double[] home(LegKinematics kin, V3 stand, double[] q0, double lift) {
        double here = clearance(kin, stand, q0, lift, 0, 0), best = here, bx = 0, bz = 0;
        if (here >= HOME_NEED) return new double[]{0, 0};
        int n = (int) Math.round(HOME_SEARCH / HOME_STEP);
        for (int ix = -n; ix <= n; ix++)
            for (int iz = -n; iz <= n; iz++) {
                double x = ix * HOME_STEP, z = iz * HOME_STEP, len = Math.hypot(x, z);
                if (len > HOME_SEARCH || len > HOME_CAP) continue;
                double c = clearance(kin, stand, q0, lift, x, z) - HOME_PULL * len;
                if (c > best + 1e-9) {
                    best = c;
                    bx = x;
                    bz = z;
                }
            }
        return new double[]{bx, bz};
    }

    @Override
    double homeX(int i) {
        return walking ? home[i][0] : 0;
    }

    @Override
    double homeZ(int i) {
        return walking ? home[i][1] : 0;
    }

    @Override
    public String info() {
        return "gait=free " + super.info();
    }

    @Override
    public double swingProgress(double phase) {
        return phase;
    }

    @Override
    public double swingLeft(double phase) {
        return (1 - phase) * swingT / pace;
    }

    @Override
    public double swingLeft(int i, double phase) {
        return (1 - phase) * (st[i].started ? st[i].dur : swingT) / pace;
    }

    @Override
    public Out[] step(WalkCommand cmd, double dt) {
        this.dt = dt;
        double[] want = {clip(cmd.vx()), clip(cmd.vz()), clip(cmd.omega())};
        boolean moving = want[0] != 0 || want[1] != 0 || want[2] != 0;
        int active = 0;
        for (int a = 0; a < 3; a++) {
            motion(a, want[a], dt);
            if (lang[a] > 0) active++;
        }
        walking = moving || active > 0;
        stride();
        double k = frozen ? 0 : pace;
        double h = active > 1 ? c.lift() / 1.4 : c.lift();
        boolean steady = balanced(-1);
        for (int i = 0; i < legs.length; i++) {
            double track = frozen ? 0 : Math.min(steady ? k : 1, follow(i));
            fly(i, track * dt, h);
        }
        hold = '0';
        for (int i = 0; i < legs.length; i++) {
            stood[i] = st[i].started ? 0 : stood[i] + dt;
            airTime[i] = st[i].started ? airTime[i] + dt : 0;
            if (grounded == null || grounded[i]) spent[i] = false;
        }
        int pending = frozen ? -1 : liftDue(moving);
        advance(k * dt / stanceSec);
        lean(pending);
        running = walking || airborne() > 0;
        Out[] out = new Out[legs.length];
        for (int i = 0; i < legs.length; i++) {
            State s = st[i];
            V3 tip = legs[i].stand().add(new V3(s.px, s.lift, s.pz)).sub(shift);
            V3 land = s.started ? legs[i].stand().add(new V3(homeX(i) - 0.5 * s.ulx, 0, homeZ(i) - 0.5 * s.ulz)).sub(shift) : tip;
            out[i] = new Out(tip, s.started, s.started ? s.prev : 0, land);
        }
        return out;
    }

    // ponytail: the foot waits for its own joints with a linear brake between LAG_OK and LAG_STOP blocks of lag; upgrade path is the real joint torque margin
    private double follow(int i) {
        if (lag == null) return 1;
        double base = Math.max(MIN_TRACK, Math.min(1, (LAG_STOP - lag[i]) / (LAG_STOP - LAG_OK)));
        if (airTime[i] <= SWING_MAX) return base;
        double escape = Math.min(1, (airTime[i] - SWING_MAX) / SWING_RECOVER);
        return base + (1 - base) * escape;
    }

    private static double ease(double x) {
        double t = Math.max(0, Math.min(1, x));
        return t * t * (3 - 2 * t);
    }

    @Override
    void swing(State s, double t, double tx, double tz, double h) {
        double len = Math.hypot(tx - s.f0x, tz - s.f0z);
        double top = Math.min(FREE_LIFT_CAP, Math.max(h * Math.min(1, len / c.liftFull()), LIFT_FLOOR * c.lift()));
        double v1x = s.ulx / stanceSec, v1z = s.ulz / stanceSec;
        if (t < RISE) {
            s.px = s.f0x + s.v0x * s.dur * t;
            s.pz = s.f0z + s.v0z * s.dur * t;
        } else if (t > 1 - FALL) {
            s.px = tx + v1x * s.dur * (t - 1);
            s.pz = tz + v1z * s.dur * (t - 1);
        } else {
            double dur = (1 - RISE - FALL) * s.dur, q = (t - RISE) / (1 - RISE - FALL);
            double q2 = q * q, q3 = q2 * q, q4 = q3 * q, q5 = q4 * q;
            double hp0 = 1 - 10 * q3 + 15 * q4 - 6 * q5, hv0 = q - 6 * q3 + 8 * q4 - 3 * q5;
            double hv1 = -4 * q3 + 7 * q4 - 3 * q5, hp1 = 10 * q3 - 15 * q4 + 6 * q5;
            double ax = s.f0x + s.v0x * s.dur * RISE, az = s.f0z + s.v0z * s.dur * RISE;
            double bx = tx - v1x * s.dur * FALL, bz = tz - v1z * s.dur * FALL;
            s.px = ax * hp0 + s.v0x * dur * hv0 + v1x * dur * hv1 + bx * hp1;
            s.pz = az * hp0 + s.v0z * dur * hv0 + v1z * dur * hv1 + bz * hp1;
        }
        s.lift = top * ease(t / RISE) * ease((1 - t) / FALL);
    }

    private V3 goal(int i, double x, double z) {
        State s = st[i];
        double hx = homeX(i), hz = homeZ(i), tx = -0.5 * x, tz = -0.5 * z;
        double k = room(tx, tz, s.sx, s.sz, legs[i].reachAt(x, z));
        return new V3(hx + tx + k * s.sx, 0, hz + tz + k * s.sz);
    }

    private void fly(int i, double step, double h) {
        State s = st[i];
        if (!s.started) return;
        s.prev = Math.min(1, s.prev + step / s.dur);
        slew(s, i);
        V3 to = goal(i, s.ulx, s.ulz);
        swing(s, s.prev, to.x(), to.z(), h);
        if (s.prev < 1) return;
        s.started = false;
        s.px = to.x();
        s.pz = to.z();
        s.lift = 0;
    }

    private boolean loose(int i, boolean moving) {
        return moving && grounded != null && !grounded[i] && stood[i] > LOOSE_AFTER && !spent[i];
    }

    private int liftDue(boolean moving) {
        double[] error = new double[legs.length];
        double[] score = new double[legs.length];
        List<Integer> due = new ArrayList<>();
        preShift = -1;
        double threshold = moving ? MIN_ERROR : REST_ERROR;
        double preThreshold = ANTICIPATE * threshold;
        double preBest = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < legs.length; i++) {
            if (st[i].started) continue;
            V3 to = goal(i, ux[i], uz[i]);
            error[i] = loose(i, moving) ? LOOSE_ERROR : moving ? Math.hypot(st[i].px - to.x(), st[i].pz - to.z()) : Math.hypot(st[i].px, st[i].pz);
            double s = error[i] + orderBias(i) + MARGIN_WEIGHT * Math.max(-0.5, Math.min(1, margin(fillSupports(i, false))));
            score[i] = s;
            if (error[i] > threshold) due.add(i);
            if (error[i] > preThreshold && s > preBest) {
                preBest = s;
                preShift = i;
            }
        }
        due.sort((a, b) -> Double.compare(score[b], score[a]));
        boolean late = waited >= contactWait;
        boolean level = level();
        boolean forced = timeout > 0 && waited >= FORCE_AFTER * timeout;
        int blocked = -1;
        for (int i : due) {
            if (airborne() >= maxAir || !late && error[i] < SAME_ERROR * error[due.get(0)]) break;
            int firmN = fillSupports(i, true);
            boolean firm = margin(firmN) >= tolerance;
            int roomN = fillSupports(i, false);
            boolean room = margin(roomN) >= tolerance;
            if ((idle(i) || balanced(i)) && (firm || late && (level || forced) && (room || timeout > 0 && waited >= timeout) && (firmN >= 3 || idle(i) || fillSupports(-1, true) == 0))) {
                if (!firm && timeout > 0) expired = room ? 'c' : 'm';
                lift(i);
            } else if (blocked < 0) {
                blocked = i;
            }
        }
        if (airborne() > 0) {
            waited = 0;
            return -1;
        }
        if (blocked < 0) {
            waited = 0;
        } else {
            waited += dt;
            hold = margin(fillSupports(blocked, false)) >= tolerance ? 'c' : 'm';
        }
        return blocked;
    }

    private double orderBias(int i) {
        if (lastLift < 0) return 0;
        if (i == lastLift) return -SAME_LEG_PENALTY;
        V3 a = legs[lastLift].stand(), b = legs[i].stand();
        boolean sameEnd = (a.x() - cx) * (b.x() - cx) > 0;
        boolean sameSide = (a.z() - cz) * (b.z() - cz) > 0;
        if (!sameEnd && !sameSide) return DIAG_BONUS;
        if (!sameEnd) return END_SWITCH_BONUS;
        return -SAME_END_PENALTY;
    }

    private void lift(int i) {
        State s = st[i];
        lastLift = i;
        spent[i] = grounded != null && !grounded[i];
        s.started = true;
        s.prev = 0;
        s.f0x = s.px;
        s.f0z = s.pz;
        s.ulx = ux[i];
        s.ulz = uz[i];
        s.v0x = ux[i] / stanceSec;
        s.v0z = uz[i] / stanceSec;
        s.sx = s.sz = aimX[i] = aimZ[i] = 0;
        V3 to = goal(i, s.ulx, s.ulz);
        s.dur = swingT * Math.max(SWING_SHORT, Math.min(1, Math.hypot(to.x() - s.f0x, to.z() - s.f0z) / SWING_FULL_LEN));
    }

    private void advance(double f) {
        if (f <= 0) return;
        for (int i = 0; i < legs.length; i++) {
            State s = st[i];
            if (s.started) continue;
            double x = s.px + ux[i] * f - homeX(i), z = s.pz + uz[i] * f - homeZ(i), r = Math.hypot(x, z);
            if (r > legs[i].reachAt(x, z) && r > Math.hypot(s.px - homeX(i), s.pz - homeZ(i))) return;
        }
        boolean air = airborne() > 0;
        if (air && !balanced(-1)) return;
        if (!air) {
            move(f);
            return;
        }
        double floor = Math.min(tolerance, margin(fillSupports(-1, false))) - 1e-9;
        double step = f;
        for (int k = 0; k < 4; k++) {
            move(step);
            if (margin(fillSupports(-1, false)) >= floor) return;
            move(-step);
            step *= 0.5;
        }
    }

    private void move(double f) {
        for (int i = 0; i < legs.length; i++) {
            if (st[i].started) continue;
            st[i].px += ux[i] * f;
            st[i].pz += uz[i] * f;
        }
    }

    private void lean(int pending) {
        int focus = pending >= 0 ? pending : airborne() == 0 && level() ? preShift : -1;
        int n = fillSupports(focus, false);
        V3 at = centre(n), goal = ZERO;
        if (at != null && shiftMax > 0 && (focus >= 0 || airborne() > 0)) {
            goal = PresetFitter.push(supportBuf, n, at, Math.max(INSET, tolerance + 0.1)).sub(at);
            if (goal.len() > shiftMax) goal = goal.mul(shiftMax / goal.len());
        }
        slide(goal);
        double m = margin(fillSupports(-1, false));
        live = m == Double.NEGATIVE_INFINITY ? Double.NaN : m;
    }

    private boolean level() {
        return gravity.y() >= TILT_LIFT_COS || aligned <= TILT_ALIGNED;
    }

    private boolean idle(int i) {
        return grounded != null && !grounded[i];
    }

    private int airborne() {
        int n = 0;
        for (State s : st)
            if (s.started) n++;
        return n;
    }

    private int fillSupports(int without, boolean contact) {
        int n = 0;
        for (int i = 0; i < legs.length; i++)
            if (i != without && !st[i].started && (!contact || grounded == null || grounded[i]))
                supportBuf[n++] = legs[i].stand().add(new V3(st[i].px, 0, st[i].pz));
        return n;
    }

    private V3 centre(int n) {
        if (n < 3) return null;
        if (com != null) return weight(n);
        V3 sum = ZERO;
        for (Leg l : legs) sum = sum.add(l.stand().mul(1.0 / legs.length));
        return sum;
    }

    private V3 weight(int n) {
        if (com == null || n < 3 || gravity.y() < 0.5) return null;
        double y = 0;
        for (int i = 0; i < n; i++) y += supportBuf[i].y() / n;
        return com.sub(gravity.mul((com.y() - y) / gravity.y()));
    }

    private double margin(int n) {
        V3 at = centre(n);
        return at == null ? Double.NEGATIVE_INFINITY : PresetFitter.edge(supportBuf, n, at.add(shift))[0];
    }
}
