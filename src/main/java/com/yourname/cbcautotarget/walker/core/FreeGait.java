package com.yourname.cbcautotarget.walker.core;

import com.yourname.cbcautotarget.walker.model.LegSpec;
import com.yourname.cbcautotarget.walker.model.PresetDef;
import com.yourname.cbcautotarget.walker.model.Rig;
import com.yourname.cbcautotarget.walker.model.WalkCommand;
import java.util.ArrayList;
import java.util.List;

public final class FreeGait extends GaitEngine {
    public static final String NAME = "free";
    public static final int MIN_LEGS = 4;
    private static final double MIN_ERROR = 0.25;
    private static final double SAME_ERROR = 0.8;
    private static final double LOOSE_AFTER = 0.4;
    private static final double REST_ERROR = 0.05;
    private static final double[] DROPS = {0, 0.5};
    private static final double HOME_CAP = 2;
    private static final double HOME_STEP = 0.2;
    private static final double HOME_CLEAR = 1.2;
    private static final double HOME_NEED = 0.6;
    private static final double HOME_PULL = 0.05;
    private static final int HOME_DIRS = 8;
    private static final double SPAN_KEEP = 0.8;
    private static final double HOME_SEARCH = 1.6;

    private final double[] stood = new double[legs.length];
    private final boolean[] spent = new boolean[legs.length];
    private final double[][] home;
    private boolean walking;

    private FreeGait(GaitEngine base, double[][] home, List<Leg> list) {
        super(base.c, list);
        tall = base.tall;
        this.home = home;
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
            list.add(new Leg(l.stand(), l.center(), l.reach(), l.phase(), sp));
        }
        return new FreeGait(base, home, list);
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
        return (1 - phase) * swingSec / pace;
    }

    @Override
    public Out[] step(WalkCommand cmd, double dt) {
        this.dt = dt;
        double[] want = {clip(cmd.vx()), clip(cmd.vz()), clip(cmd.omega())};
        boolean moving = want[0] != 0 || want[1] != 0 || want[2] != 0;
        walking = moving;
        int active = 0;
        for (int a = 0; a < 3; a++) {
            if (moving) motion(a, want[a], dt);
            else sign[a] = lang[a] = 0;
            if (lang[a] > 0) active++;
        }
        stride();
        double k = frozen ? 0 : pace;
        double h = active > 1 ? c.lift() / 1.4 : c.lift();
        for (int i = 0; i < legs.length; i++) fly(i, k * dt / swingSec, h);
        hold = '0';
        for (int i = 0; i < legs.length; i++) {
            stood[i] = st[i].started ? 0 : stood[i] + dt;
            if (grounded == null || grounded[i]) spent[i] = false;
        }
        int pending = frozen ? -1 : liftDue(moving);
        advance(k * dt / stanceSec);
        lean(pending);
        running = moving || airborne() > 0;
        Out[] out = new Out[legs.length];
        for (int i = 0; i < legs.length; i++) {
            State s = st[i];
            V3 tip = legs[i].stand().add(new V3(s.px, s.lift, s.pz)).sub(shift);
            V3 land = s.started ? legs[i].stand().add(new V3(homeX(i) - 0.5 * s.ulx, 0, homeZ(i) - 0.5 * s.ulz)).sub(shift) : tip;
            out[i] = new Out(tip, s.started, s.started ? s.prev : 0, land);
        }
        return out;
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
        s.prev = Math.min(1, s.prev + step);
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
        List<Integer> due = new ArrayList<>();
        for (int i = 0; i < legs.length; i++) {
            if (st[i].started) continue;
            V3 to = goal(i, ux[i], uz[i]);
            error[i] = loose(i, moving) ? Double.MAX_VALUE : moving ? Math.hypot(st[i].px - to.x(), st[i].pz - to.z()) : Math.hypot(st[i].px, st[i].pz);
            if (error[i] > (moving ? MIN_ERROR : REST_ERROR)) due.add(i);
        }
        due.sort((a, b) -> Double.compare(error[b], error[a]));
        boolean late = waited >= contactWait;
        int blocked = -1;
        for (int i : due) {
            if (airborne() >= legs.length / 2 || !late && error[i] < SAME_ERROR * error[due.get(0)]) break;
            boolean firm = margin(supports(i, true)) >= tolerance;
            if (firm || late && margin(supports(i, false)) >= tolerance && (supports(i, true).length >= 3 || supports(-1, true).length == 0)) {
                if (!firm && timeout > 0) expired = 'c';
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
            hold = margin(supports(blocked, false)) >= tolerance ? 'c' : 'm';
        }
        return blocked;
    }

    private void lift(int i) {
        State s = st[i];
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
        double before = air ? margin(supports(-1, false)) : 0;
        move(f);
        if (air && margin(supports(-1, false)) < Math.min(tolerance, before) - 1e-9) move(-f);
    }

    private void move(double f) {
        for (int i = 0; i < legs.length; i++) {
            if (st[i].started) continue;
            st[i].px += ux[i] * f;
            st[i].pz += uz[i] * f;
        }
    }

    private void lean(int pending) {
        V3[] on = supports(pending, false);
        V3 at = centre(on), goal = ZERO;
        if (at != null && shiftMax > 0 && (pending >= 0 || airborne() > 0)) {
            goal = PresetFitter.push(on, on.length, at, Math.max(INSET, tolerance + 0.1)).sub(at);
            if (goal.len() > shiftMax) goal = goal.mul(shiftMax / goal.len());
        }
        slide(goal);
        double m = margin(supports(-1, false));
        live = m == Double.NEGATIVE_INFINITY ? Double.NaN : m;
    }

    private int airborne() {
        int n = 0;
        for (State s : st)
            if (s.started) n++;
        return n;
    }

    private V3[] supports(int without, boolean contact) {
        List<V3> on = new ArrayList<>();
        for (int i = 0; i < legs.length; i++)
            if (i != without && !st[i].started && (!contact || grounded == null || grounded[i]))
                on.add(legs[i].stand().add(new V3(st[i].px, 0, st[i].pz)));
        return on.toArray(new V3[0]);
    }

    private V3 centre(V3[] on) {
        if (on.length < 3) return null;
        if (com != null) return weight(on);
        V3 sum = ZERO;
        for (Leg l : legs) sum = sum.add(l.stand().mul(1.0 / legs.length));
        return sum;
    }

    private double margin(V3[] on) {
        V3 at = centre(on);
        return at == null ? Double.NEGATIVE_INFINITY : PresetFitter.edge(on, on.length, at.add(shift))[0];
    }
}
