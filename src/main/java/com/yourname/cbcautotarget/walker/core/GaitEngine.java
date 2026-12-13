package com.yourname.cbcautotarget.walker.core;

import com.yourname.cbcautotarget.walker.model.LegSpec;
import com.yourname.cbcautotarget.walker.model.PresetDef;
import com.yourname.cbcautotarget.walker.model.Rig;
import com.yourname.cbcautotarget.walker.model.WalkCommand;
import java.util.ArrayList;
import java.util.List;

public final class GaitEngine {
    public record Axis(double max, double up, double down) {}

    public record Config(double cycle, double swing, double lift, double liftFull, double stepLimit, Axis fwd, Axis side, Axis turn) {}

    public record Leg(V3 stand, V3 center, double reach, double phase) {}

    public record Out(V3 tip, boolean swing, double phase, V3 land) {}

    // ponytail: fixed ratios because PresetDef v1 has no fields for them; upgrade path is PresetDef v2 and the GUI
    private static final V3 UP = new V3(0, 1, 0);
    private static final double MARGIN = 0.9;
    private static final double MIN_RADIUS = 0.3;
    private static final double LIFT_KEEP = 0.6;
    private static final double LIFT_STEP = 0.25;
    private static final double RADIUS_STEP = 0.1;
    private static final double RADIUS_CAP = 4;
    private static final int DIRS = 8;
    private static final double TURN_RATIO = 0.6;
    private static final double LIFT_FULL_RATIO = 2.0 / 3;
    private static final double ACTIVE_LIFT_DIV = 1.4;
    private static final double WANT_RADIUS = 1.8;
    private static final double SHIFT_RATE = 2;
    private static final double DROP_STEP = 0.25;
    private static final int DROP_STEPS = 12;

    private static final class State {
        boolean started;
        double prev, ulx, ulz, f0x, f0z, v0x, v0z, px, pz, lift, sx, sz;
    }

    private final Config c;
    private final Leg[] legs;
    private final State[] st;
    private final double[] tanX, tanZ, ux, uz, aimX, aimZ;
    private final Axis[] axes;
    private final double[] sign = new double[3], lang = new double[3];
    private final double stanceSec, swingSec;
    private double drop, margin, dt;
    private boolean running;
    private double pace = 1;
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
        aimX = new double[n];
        aimZ = new double[n];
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
        return of(rig, p, 1);
    }

    public static GaitEngine of(Rig rig, PresetDef p, double speed) {
        List<Leg> legs = new ArrayList<>();
        double r = Double.MAX_VALUE;
        for (LegSpec l : rig.legs()) r = Math.min(r, new LegKinematics(l).reach());
        double lift = p.lift() * r;
        List<V3> level = level(rig);
        double drop = drop(rig, level, WANT_RADIUS);
        for (int i = 0; i < level.size(); i++) {
            LegSpec l = rig.legs().get(i);
            LegKinematics kin = new LegKinematics(l);
            double[] q0 = zero(l);
            V3 st = level.get(i).add(new V3(0, drop, 0));
            String name = l.slot().side() + " " + l.slot().index();
            if (!kin.solve(st, UP, q0).reached()) throw new IllegalArgumentException("поза скана недостижима для IK, нога " + name);
            double base = radius(kin, st, q0, 0);
            if (base < MIN_RADIUS) throw new IllegalArgumentException("в позе скана нога " + name + " не может шагнуть: запас " + base);
            double lifted = lift;
            while (lifted > 0 && !ring(kin, st, q0, lifted, LIFT_KEEP * base)) lifted -= LIFT_STEP;
            lift = Math.max(0, Math.min(lift, lifted));
            legs.add(new Leg(st, st, MARGIN * radius(kin, st, q0, lift), PresetFitter.phase(p, l.slot())));
        }
        double step = p.stepLength() * r;
        Axis f = new Axis(step, step / p.rampUpSeconds(), step / p.rampDownSeconds());
        double t = step * TURN_RATIO;
        Axis turn = new Axis(t, t / p.rampUpSeconds(), t / p.rampDownSeconds());
        GaitEngine g = new GaitEngine(new Config(PresetFitter.cycle(p, r, speed), 1 - p.duty(), lift, lift * LIFT_FULL_RATIO, step, f, f, turn), legs);
        g.drop = drop;
        V3 com = new V3(0, 0, 0);
        for (LegSpec l : rig.legs()) com = com.add(l.hip().mul(1.0 / legs.size()));
        g.margin = PresetFitter.margin(legs.stream().map(Leg::stand).toList(), legs.stream().mapToDouble(Leg::phase).toArray(), 1 - p.duty(), com);
        return g;
    }

    private static double[] zero(LegSpec l) {
        double[] q0 = new double[l.joints().size()];
        for (int i = 0; i < q0.length; i++) q0[i] = l.joints().get(i).zeroAngle();
        return q0;
    }

    private static List<V3> level(Rig rig) {
        double y = 0, z = 0;
        for (LegSpec l : rig.legs()) {
            y += l.tip().y() / rig.legs().size();
            z += Math.abs(l.tip().z()) / rig.legs().size();
        }
        List<V3> out = new ArrayList<>();
        for (LegSpec l : rig.legs()) {
            double x = rig.legs().stream().filter(o -> o.slot().index() == l.slot().index()).mapToDouble(o -> o.tip().x()).average().orElse(l.tip().x());
            out.add(new V3(x, y, Math.copySign(z, l.tip().z())));
        }
        return out;
    }

    public static double drop(Rig rig) {
        return drop(rig, WANT_RADIUS);
    }

    public static double drop(Rig rig, double want) {
        return drop(rig, rig.legs().stream().map(LegSpec::tip).toList(), want);
    }

    // ponytail: linear scan over fixed steps with best-effort fallback when the wanted radius is unreachable; upgrade path is a per-leg search
    private static double drop(Rig rig, List<V3> stands, double want) {
        double best = -1;
        int pick = 0;
        for (int n = 0; n <= DROP_STEPS; n++) {
            double r = stepRadius(rig, stands, n);
            if (r >= want) return -n * DROP_STEP;
            if (r > best) {
                best = r;
                pick = n;
            }
        }
        return -pick * DROP_STEP;
    }

    private static double stepRadius(Rig rig, List<V3> stands, int steps) {
        double m = Double.MAX_VALUE;
        for (int i = 0; i < stands.size(); i++)
            m = Math.min(m, radius(new LegKinematics(rig.legs().get(i)), stands.get(i).add(new V3(0, -steps * DROP_STEP, 0)), zero(rig.legs().get(i)), 0));
        return m;
    }

    private static boolean ring(LegKinematics kin, V3 stand, double[] q0, double lift, double r) {
        if (!kin.solve(new V3(stand.x(), stand.y() + lift, stand.z()), UP, q0).reached()) return false;
        for (int d = 0; d < DIRS; d++) {
            double a = 2 * Math.PI * d / DIRS;
            if (!kin.solve(new V3(stand.x() + r * Math.cos(a), stand.y() + lift, stand.z() + r * Math.sin(a)), UP, q0).reached()) return false;
        }
        return true;
    }

    private static double radius(LegKinematics kin, V3 stand, double[] q0, double lift) {
        double best = Double.MAX_VALUE;
        for (int d = 0; d < DIRS; d++) {
            double a = 2 * Math.PI * d / DIRS, r = 0;
            while (r < RADIUS_CAP && kin.solve(new V3(stand.x() + (r + RADIUS_STEP) * Math.cos(a), stand.y() + lift, stand.z() + (r + RADIUS_STEP) * Math.sin(a)), UP, q0).reached()) r += RADIUS_STEP;
            best = Math.min(best, r);
        }
        return kin.solve(new V3(stand.x(), stand.y() + lift, stand.z()), UP, q0).reached() ? best : 0;
    }

    public String info() {
        StringBuilder sb = new StringBuilder("lift=" + c.lift() + " drop=" + drop + " cycle=" + c.cycle() + " margin=" + margin);
        for (Leg l : legs) sb.append(" [stand=").append(l.stand()).append(" reach=").append(l.reach()).append(']');
        return sb.toString();
    }

    public double margin() {
        return margin;
    }

    public V3 stand(int i) {
        return legs[i].stand();
    }

    public void pace(double k) {
        pace = Math.max(1e-3, Math.min(1, k));
    }

    public boolean running() {
        return running;
    }

    public void aim(int i, double x, double z) {
        aimX[i] = x;
        aimZ[i] = z;
    }

    public double swingProgress(double phase) {
        return phase / c.swing();
    }

    public double swingLeft(double phase) {
        return Math.max(0, c.swing() - phase) * c.cycle() / pace;
    }

    public Out[] step(WalkCommand cmd, double dt) {
        this.dt = dt;
        double[] want = {clip(cmd.vx()), clip(cmd.vz()), clip(cmd.omega())};
        Out[] out = new Out[legs.length];
        if (want[0] == 0 && want[1] == 0 && want[2] == 0) {
            if (running || lang[0] != 0 || lang[1] != 0 || lang[2] != 0) reset();
            for (int i = 0; i < legs.length; i++) out[i] = new Out(legs[i].stand(), false, 0, legs[i].stand());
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
            out[i] = new Out(t, p < c.swing(), p, legs[i].stand().add(new V3(-0.5 * s.ulx, 0, -0.5 * s.ulz)));
        }
        phase = (phase + pace * dt / c.cycle()) % 1;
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
        if (p < c.swing()) slew(s, i);
        V3 a = legs[i].stand().sub(legs[i].center());
        double k = Math.min(room(a.x() + tx, a.z() + tz, s.sx, s.sz, legs[i].reach()), room(a.x() + ex, a.z() + ez, s.sx, s.sz, legs[i].reach()));
        tx += k * s.sx;
        tz += k * s.sz;
        ex += k * s.sx;
        ez += k * s.sz;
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

    private void slew(State s, int i) {
        double dx = aimX[i] - s.sx, dz = aimZ[i] - s.sz, d = Math.hypot(dx, dz), m = SHIFT_RATE * dt, k = d > m ? m / d : 1;
        s.sx += dx * k;
        s.sz += dz * k;
    }

    private static double room(double ex, double ez, double sx, double sz, double r) {
        double ss = sx * sx + sz * sz, ee = ex * ex + ez * ez, b = ex * sx + ez * sz;
        if (ss < 1e-12) return 1;
        return ee >= r * r ? 0 : Math.min(1, (-b + Math.sqrt(b * b + ss * (r * r - ee))) / ss);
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
