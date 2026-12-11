package com.yourname.cbcautotarget.walker.core;

import com.yourname.cbcautotarget.walker.model.LegSpec;
import com.yourname.cbcautotarget.walker.model.PresetDef;
import com.yourname.cbcautotarget.walker.model.Rig;
import com.yourname.cbcautotarget.walker.model.Side;
import com.yourname.cbcautotarget.walker.model.WalkCommand;
import java.util.ArrayList;
import java.util.List;

public final class GaitEngine {
    public record Axis(double max, double up, double down) {}

    public record Config(double cycle, double swing, double lift, double liftFull, double stepLimit, Axis fwd, Axis side, Axis turn) {}

    public record Leg(V3 stand, V3 center, double reach, double phase) {}

    public record Out(V3 tip, boolean swing, double phase) {}

    // ponytail: fixed ratios because PresetDef v1 has no fields for them; upgrade path is PresetDef v2 and the GUI
    private static final double REACH_FRAC = 0.9;
    private static final double SPREAD = 0.25;
    private static final double TURN_RATIO = 0.6;
    private static final double LIFT_FULL_RATIO = 2.0 / 3;
    private static final double ACTIVE_LIFT_DIV = 1.4;

    private static final class State {
        boolean started;
        double prev, ulx, ulz, f0x, f0z, v0x, v0z, px, pz, lift;
    }

    private final Config c;
    private final Leg[] legs;
    private final State[] st;
    private final double[] tanX, tanZ, ux, uz;
    private final Axis[] axes;
    private final double[] sign = new double[3], lang = new double[3];
    private final double stanceSec, swingSec;
    private boolean running;
    private double phase;

    public GaitEngine(Config config, List<Leg> legList) {
        c = config;
        legs = legList.toArray(new Leg[0]);
        int n = legs.length;
        st = new State[n];
        tanX = new double[n];
        tanZ = new double[n];
        ux = new double[n];
        uz = new double[n];
        axes = new Axis[]{c.fwd(), c.side(), c.turn()};
        stanceSec = (1 - c.swing()) * c.cycle();
        swingSec = c.swing() * c.cycle();
        double cx = 0, cz = 0;
        for (Leg l : legs) {
            cx += l.stand().x() / n;
            cz += l.stand().z() / n;
        }
        for (int i = 0; i < n; i++) {
            st[i] = new State();
            double dx = legs[i].stand().x() - cx, dz = legs[i].stand().z() - cz, r = Math.hypot(dx, dz);
            tanX[i] = r < 1e-9 ? 0 : dz / r;
            tanZ[i] = r < 1e-9 ? 0 : -dx / r;
        }
    }

    public static GaitEngine of(Rig rig, PresetDef p) {
        List<Leg> legs = new ArrayList<>();
        double cx = 0, cz = 0, r = Double.MAX_VALUE;
        for (LegSpec l : rig.legs()) {
            cx += l.hip().x() / rig.legs().size();
            cz += l.hip().z() / rig.legs().size();
            r = Math.min(r, new LegKinematics(l).reach().radius());
        }
        for (LegSpec l : rig.legs()) {
            PresetDef.SlotPhase sp = p.slots().stream().filter(s -> s.slot().equals(l.slot())).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("в пресете нет слота " + l.slot().side() + " " + l.slot().index()));
            LegKinematics.Reach rc = new LegKinematics(l).reach();
            double hx = rc.tipOffset().x(), hz = rc.tipOffset().z(), h = Math.hypot(hx, hz);
            // ponytail: the ankle-to-tip horizontal part turns with the leg yaw, so it is subtracted whole; ceiling is a shorter stride, upgrade is an exact per-yaw reach
            double allowed = Math.max(0.1 * rc.radius(), REACH_FRAC * rc.radius() - h);
            V3 center = rc.pivot().add(new V3(0, rc.tipOffset().y(), 0));
            double dx = l.hip().x() - cx, dz = l.hip().z() - cz, d = Math.hypot(dx, dz);
            if (d < 0.05) {
                dx = 0;
                dz = l.slot().side() == Side.LEFT ? -1 : 1;
                d = 1;
            }
            V3 stand = new V3(l.hip().x() + dx / d * SPREAD * rc.radius(), l.hip().y() - p.stance() * rc.radius(), l.hip().z() + dz / d * SPREAD * rc.radius());
            if (stand.sub(center).len() > allowed)
                throw new IllegalArgumentException("стойка ноги " + l.slot().side() + " " + l.slot().index() + " вне досягаемости");
            legs.add(new Leg(stand, center, allowed, sp.phase()));
        }
        double step = p.stepLength() * r;
        Axis f = new Axis(step, step / p.rampUpSeconds(), step / p.rampDownSeconds());
        double t = step * TURN_RATIO;
        Axis turn = new Axis(t, t / p.rampUpSeconds(), t / p.rampDownSeconds());
        double lift = p.lift() * r;
        return new GaitEngine(new Config(p.cycleSeconds(), 1 - p.duty(), lift, lift * LIFT_FULL_RATIO, step, f, f, turn), legs);
    }

    public V3 stand(int i) {
        return legs[i].stand();
    }

    public boolean running() {
        return running;
    }

    public Out[] step(WalkCommand cmd, double dt) {
        double[] want = {clip(cmd.vx()), clip(cmd.vz()), clip(cmd.omega())};
        Out[] out = new Out[legs.length];
        if (want[0] == 0 && want[1] == 0 && want[2] == 0) {
            if (running || lang[0] != 0 || lang[1] != 0 || lang[2] != 0) reset();
            for (int i = 0; i < legs.length; i++) out[i] = new Out(legs[i].stand(), false, 0);
            return out;
        }
        int active = 0;
        for (int a = 0; a < 3; a++) {
            motion(a, want[a], dt);
            if (lang[a] > 0) active++;
        }
        running = true;
        stride();
        double h = active > 1 ? c.lift() / ACTIVE_LIFT_DIV : c.lift();
        for (int i = 0; i < legs.length; i++) {
            double p = leg(i, phase, h);
            State s = st[i];
            V3 t = legs[i].stand().add(new V3(s.px, s.lift, s.pz));
            out[i] = new Out(t, p < c.swing(), p);
        }
        phase = (phase + dt / c.cycle()) % 1;
        return out;
    }

    private void motion(int a, double want, double dt) {
        Axis ax = axes[a];
        double target = Math.abs(want) * ax.max(), sgn = Math.signum(want);
        if (want != 0 && (sign[a] == 0 || sign[a] == sgn)) {
            sign[a] = sgn;
            lang[a] = lang[a] < target ? Math.min(lang[a] + ax.up() * dt, target) : Math.max(lang[a] - ax.down() * dt, target);
        } else {
            lang[a] -= ax.down() * dt;
            if (lang[a] <= 0) {
                lang[a] = 0;
                sign[a] = sgn;
            }
        }
    }

    private void stride() {
        double fl = sign[0] * lang[0], sr = sign[1] * lang[1], rl = sign[2] * lang[2], worst = 0;
        for (int i = 0; i < legs.length; i++) {
            ux[i] = -fl + rl * tanX[i];
            uz[i] = -sr + rl * tanZ[i];
            worst = Math.max(worst, Math.hypot(ux[i], uz[i]));
        }
        double k = worst > c.stepLimit() ? c.stepLimit() / worst : 1;
        for (int i = 0; i < legs.length; i++) {
            ux[i] *= k;
            uz[i] *= k;
        }
        k = 1;
        for (int i = 0; i < legs.length; i++) {
            double dx = ux[i] * 0.5, dz = uz[i] * 0.5, dd = dx * dx + dz * dz;
            if (dd <= 1e-9) continue;
            V3 a = legs[i].stand().sub(legs[i].center());
            double aa = a.dot(a), rr = legs[i].reach() * legs[i].reach(), ad = Math.abs(a.x() * dx + a.z() * dz);
            k = Math.min(k, aa >= rr ? 0 : (-ad + Math.sqrt(ad * ad - dd * (aa - rr))) / dd);
        }
        if (k < 1)
            for (int i = 0; i < legs.length; i++) {
                ux[i] *= k;
                uz[i] *= k;
            }
    }

    private double leg(int i, double ph, double h) {
        State s = st[i];
        double p = (ph + legs[i].phase()) % 1;
        if (!s.started) {
            s.ulx = 0;
            s.ulz = 0;
        } else if (p < s.prev) {
            s.v0x = s.ulx / stanceSec;
            s.v0z = s.ulz / stanceSec;
            s.ulx = ux[i];
            s.ulz = uz[i];
            s.f0x = s.px;
            s.f0z = s.pz;
        }
        s.started = true;
        s.prev = p;
        double tx = -0.5 * s.ulx, tz = -0.5 * s.ulz, ex = 0.5 * s.ulx, ez = 0.5 * s.ulz;
        if (p < c.swing()) {
            double q = p / c.swing(), q2 = q * q, q3 = q2 * q, q4 = q3 * q, q5 = q4 * q;
            double hp0 = 1 - 10 * q3 + 15 * q4 - 6 * q5, hv0 = q - 6 * q3 + 8 * q4 - 3 * q5;
            double hv1 = -4 * q3 + 7 * q4 - 3 * q5, hp1 = 10 * q3 - 15 * q4 + 6 * q5;
            double v1x = s.ulx / stanceSec, v1z = s.ulz / stanceSec;
            s.px = s.f0x * hp0 + s.v0x * swingSec * hv0 + v1x * swingSec * hv1 + tx * hp1;
            s.pz = s.f0z * hp0 + s.v0z * swingSec * hv0 + v1z * swingSec * hv1 + tz * hp1;
            double len = Math.hypot(tx - s.f0x, tz - s.f0z), sn = Math.sin(Math.PI * q);
            s.lift = h * clip(len / c.liftFull(), 0, 1) * sn * Math.sqrt(sn);
        } else {
            double q = (p - c.swing()) / (1 - c.swing());
            s.px = tx + (ex - tx) * q;
            s.pz = tz + (ez - tz) * q;
            s.lift = 0;
        }
        return p;
    }

    private void reset() {
        running = false;
        phase = 0;
        java.util.Arrays.fill(sign, 0);
        java.util.Arrays.fill(lang, 0);
        for (int i = 0; i < st.length; i++) st[i] = new State();
    }

    private static double clip(double v) {
        return Double.isNaN(v) ? 0 : clip(v, -1, 1);
    }

    private static double clip(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
