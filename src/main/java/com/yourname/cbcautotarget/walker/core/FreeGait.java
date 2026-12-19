package com.yourname.cbcautotarget.walker.core;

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

    private final double[] stood = new double[legs.length];
    private final boolean[] spent = new boolean[legs.length];

    private FreeGait(GaitEngine base) {
        super(base.c, java.util.Arrays.stream(base.legs).map(l -> new Leg(l.stand(), l.center(), l.reach(), l.phase(), l.span())).toList());
        tall = base.tall;
    }

    public static FreeGait of(Rig rig, PresetDef p, double speed) {
        return new FreeGait(GaitEngine.of(rig, p, speed));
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
            V3 land = s.started ? legs[i].stand().add(new V3(-0.5 * s.ulx, 0, -0.5 * s.ulz)).sub(shift) : tip;
            out[i] = new Out(tip, s.started, s.started ? s.prev : 0, land);
        }
        return out;
    }

    private V3 goal(int i, double x, double z) {
        State s = st[i];
        double tx = -0.5 * x, tz = -0.5 * z;
        double k = room(tx, tz, s.sx, s.sz, legs[i].reachAt(x, z));
        return new V3(tx + k * s.sx, 0, tz + k * s.sz);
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
            double x = s.px + ux[i] * f, z = s.pz + uz[i] * f, r = Math.hypot(x, z);
            if (r > legs[i].reachAt(x, z) && r > Math.hypot(s.px, s.pz)) return;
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
