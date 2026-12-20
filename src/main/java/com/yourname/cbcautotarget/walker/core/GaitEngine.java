package com.yourname.cbcautotarget.walker.core;

import com.yourname.cbcautotarget.walker.model.LegSpec;
import com.yourname.cbcautotarget.walker.model.PresetDef;
import com.yourname.cbcautotarget.walker.model.Rig;
import com.yourname.cbcautotarget.walker.model.WalkCommand;
import java.util.ArrayList;
import java.util.List;

public class GaitEngine {
    public record Axis(double max, double up, double down) {}

    public record Config(double cycle, double swing, double lift, double liftFull, double stepLimit, Axis fwd, Axis side, Axis turn) {}

    public record Leg(V3 stand, V3 center, double reach, double phase, double[] span, double[] ext) {
        public Leg(V3 stand, V3 center, double reach, double phase) {
            this(stand, center, reach, phase, null, null);
        }

        public Leg(V3 stand, V3 center, double reach, double phase, double[] span) {
            this(stand, center, reach, phase, span, null);
        }

        double[] bounds(double dx, double dz) {
            double f = ((Math.atan2(dz, dx) % (2 * Math.PI) + 2 * Math.PI) % (2 * Math.PI)) / (2 * Math.PI) * EXT_DIRS, g = (f + EXT_DIRS / 2.0) % EXT_DIRS;
            return new double[]{lerp(f), lerp(g)};
        }

        private double lerp(double f) {
            int i = (int) f % EXT_DIRS;
            return ext[i] + (ext[(i + 1) % EXT_DIRS] - ext[i]) * (f - Math.floor(f));
        }

        double bias(double dx, double dz) {
            double l = Math.hypot(dx, dz);
            if (ext == null || l < 1e-9) return 0;
            double[] b = bounds(dx / l, dz / l);
            return (b[0] - b[1]) / (2 * (b[0] + b[1]));
        }

        double reachAt(double dx, double dz) {
            if (span == null) return reach;
            double f = ((Math.atan2(dz, dx) % Math.PI + Math.PI) % Math.PI) / Math.PI * span.length;
            int i = (int) f % span.length;
            return span[i] + (span[(i + 1) % span.length] - span[i]) * (f - Math.floor(f));
        }
    }

    public record Out(V3 tip, boolean swing, double phase, V3 land) {}

    // ponytail: fixed ratios because PresetDef v1 has no fields for them; upgrade path is PresetDef v2 and the GUI
    private static final V3 UP = new V3(0, 1, 0);
    private static final double MARGIN = 0.9;
    static final double MIN_RADIUS = 0.3;
    private static final double LIFT_KEEP = 0.6;
    private static final double LIFT_STEP = 0.25;
    static final double RADIUS_STEP = 0.1;
    private static final double RADIUS_CAP = 4;
    private static final double SPAN_CAP = 5;
    private static final int SPAN_DIRS = 8;
    private static final int EXT_DIRS = 16;
    // ponytail: inward cap keeps a yaw sweep clear of the hull and the neighbour leg; upgrade path is a collision check against the scanned blocks
    private static final double EXT_CAP = 2.2;
    private static final double EXT_LIFT = 0.4;
    private static final double EXT_MARGIN = 0.7;
    private static final double SPAN_LIFT = 0.5;
    private static final double SPAN_SHARE = 0.5;
    private static final int DIRS = 8;
    private static final double TURN_RATIO = 0.6;
    private static final double LIFT_FULL_RATIO = 2.0 / 3;
    private static final double ACTIVE_LIFT_DIV = 1.4;
    // ponytail: terrain-blind floor and plateau so a foot beside a block clears it before moving sideways; upgrade path is the probe's real obstacle height
    static final double LIFT_FLOOR = 0.85;
    private static final double LIFT_RISE = 0.3;
    private static final double LIFT_HOLD = 0.2;
    private static final double LIFT_WANT = 1.75;
    static final double SHIFT_RATE = 2;
    private static final double SHIFT_GAIN = 4;
    private static final double AIM_RATE = 6;
    // ponytail: fixed inset for the weight shift; upgrade path is a config value
    static final double INSET = 0.4;
    private static final double EDGE = 1e-6;
    static final V3 ZERO = new V3(0, 0, 0);

    static final class State {
        boolean started;
        double prev, ulx, ulz, f0x, f0z, v0x, v0z, px, pz, lift, sx, sz, dur;
    }

    final Config c;
    final Leg[] legs;
    final State[] st;
    final double[] tanX, tanZ, ux, uz, aimX, aimZ;
    private final Axis[] axes;
    final double[] sign = new double[3], lang = new double[3];
    final double stanceSec, swingSec;
    double margin, dt;
    boolean running;
    double pace = 1;
    boolean frozen;
    boolean tall;
    private double phase;
    double shiftMax, tolerance, timeout, contactWait, waited, live = Double.NaN;
    V3 com, gravity = UP, shift = ZERO;
    double aligned = Double.POSITIVE_INFINITY;
    boolean[] grounded;
    double[] lag;
    char hold = '0', expired = '0';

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
        return of(rig, p, speed, true);
    }

    static GaitEngine of(Rig rig, PresetDef p, double speed, boolean strict) {
        List<Leg> legs = new ArrayList<>();
        double r = Double.MAX_VALUE;
        for (LegSpec l : rig.legs()) r = Math.min(r, new LegKinematics(l).reach());
        double lift = Math.min(p.lift() * r, LIFT_WANT);
        for (int i = 0; i < rig.legs().size(); i++) {
            LegSpec l = rig.legs().get(i);
            LegKinematics kin = new LegKinematics(l);
            double[] q0 = zero(l);
            V3 st = l.tip();
            String name = l.slot().side() + " " + l.slot().index();
            if (!kin.solve(st, UP, q0).reached()) throw new IllegalArgumentException("поза скана недостижима для IK, нога " + name);
            double base = radius(kin, st, q0, 0);
            if (strict && base < MIN_RADIUS) throw new IllegalArgumentException("в позе скана нога " + name + " не может шагнуть: запас " + base);
            double lifted = lift;
            while (lifted > 0 && !ring(kin, st, q0, lifted, LIFT_KEEP * base)) lifted -= LIFT_STEP;
            lift = Math.max(0, Math.min(lift, lifted));
            legs.add(new Leg(st, st, MARGIN * radius(kin, st, q0, lift), PresetFitter.phase(p, l.slot()), span(kin, st, q0, lift * SPAN_LIFT)));
        }
        for (int i = 0; i < legs.size(); i++) {
            Leg o = legs.get(i);
            LegSpec l = rig.legs().get(i);
            legs.set(i, new Leg(o.stand(), o.center(), o.reach(), o.phase(), o.span(), extent(new LegKinematics(l), o.stand(), zero(l), lift)));
        }
        double step = p.stepLength() * r;
        Axis f = new Axis(step, step / p.rampUpSeconds(), step / p.rampDownSeconds());
        double t = step * TURN_RATIO;
        Axis turn = new Axis(t, t / p.rampUpSeconds(), t / p.rampDownSeconds());
        GaitEngine g = new GaitEngine(new Config(PresetFitter.cycle(p, r, speed), 1 - p.duty(), lift, lift * LIFT_FULL_RATIO, step, f, f, turn), legs);
        g.tall = true;
        V3 com = new V3(0, 0, 0);
        for (LegSpec l : rig.legs()) com = com.add(l.hip().mul(1.0 / legs.size()));
        g.margin = PresetFitter.margin(legs.stream().map(Leg::stand).toList(), legs.stream().mapToDouble(Leg::phase).toArray(), 1 - p.duty(), com);
        return g;
    }

    static double[] zero(LegSpec l) {
        double[] q0 = new double[l.joints().size()];
        for (int i = 0; i < q0.length; i++) q0[i] = l.joints().get(i).zeroAngle();
        return q0;
    }

    private static boolean ring(LegKinematics kin, V3 stand, double[] q0, double lift, double r) {
        if (!kin.solve(new V3(stand.x(), stand.y() + lift, stand.z()), UP, q0).reached()) return false;
        for (int d = 0; d < DIRS; d++) {
            double a = 2 * Math.PI * d / DIRS;
            if (!kin.solve(new V3(stand.x() + r * Math.cos(a), stand.y() + lift, stand.z() + r * Math.sin(a)), UP, q0).reached()) return false;
        }
        return true;
    }

    // ponytail: half-width per direction through the stand, so the yaw motor's sweep is not cut to the weakest diagonal; upgrade path is a true polygon of the reachable area
    static double[] span(LegKinematics kin, V3 stand, double[] q0, double lift) {
        double[] out = new double[SPAN_DIRS];
        for (int d = 0; d < SPAN_DIRS; d++) {
            double w = SPAN_CAP;
            for (int side = 0; side < 2; side++) {
                double a = Math.PI * (d + side * SPAN_DIRS) / SPAN_DIRS, r = 0;
                while (r < w && kin.reaches(new V3(stand.x() + (r + RADIUS_STEP) * Math.cos(a), stand.y() + lift, stand.z() + (r + RADIUS_STEP) * Math.sin(a)), UP, q0)) r += RADIUS_STEP;
                w = Math.min(w, r);
            }
            out[d] = MARGIN * SPAN_SHARE * w;
        }
        return out;
    }

    private static double[] extent(LegKinematics kin, V3 stand, double[] q0, double lift) {
        double[] out = new double[EXT_DIRS], heights = {0, lift * EXT_LIFT, lift};
        for (int d = 0; d < EXT_DIRS; d++) {
            double a = 2 * Math.PI * d / EXT_DIRS, r = 0;
            boolean ok = true;
            while (ok && r < EXT_CAP) {
                for (double h : heights) ok &= kin.reaches(new V3(stand.x() + (r + RADIUS_STEP) * Math.cos(a), stand.y() + h, stand.z() + (r + RADIUS_STEP) * Math.sin(a)), UP, q0);
                if (ok) r += RADIUS_STEP;
            }
            out[d] = r;
        }
        return out;
    }

    static double radius(LegKinematics kin, V3 stand, double[] q0, double lift) {
        double best = Double.MAX_VALUE;
        for (int d = 0; d < DIRS; d++) {
            double a = 2 * Math.PI * d / DIRS, r = 0;
            while (r < RADIUS_CAP && kin.solve(new V3(stand.x() + (r + RADIUS_STEP) * Math.cos(a), stand.y() + lift, stand.z() + (r + RADIUS_STEP) * Math.sin(a)), UP, q0).reached()) r += RADIUS_STEP;
            best = Math.min(best, r);
        }
        return kin.solve(new V3(stand.x(), stand.y() + lift, stand.z()), UP, q0).reached() ? best : 0;
    }

    public String info() {
        StringBuilder sb = new StringBuilder("lift=" + c.lift() + " cycle=" + c.cycle() + " margin=" + margin);
        for (Leg l : legs) sb.append(" [stand=").append(l.stand()).append(" reach=").append(l.reach()).append(']');
        return sb.toString();
    }

    public double margin() {
        return margin;
    }

    public double stepLength() {
        return c.stepLimit();
    }

    public V3 stand(int i) {
        return legs[i].stand();
    }

    public void freeze(boolean f) {
        frozen = f;
    }

    public void pace(double k) {
        pace = Math.max(1e-3, Math.min(1, k));
    }

    public void balance(double shiftMax, double tolerance, double timeout) {
        balance(shiftMax, tolerance, timeout, timeout);
    }

    public void balance(double shiftMax, double tolerance, double timeout, double contactTimeout) {
        this.shiftMax = shiftMax;
        this.tolerance = tolerance;
        this.timeout = timeout;
        this.contactWait = Math.min(contactTimeout, timeout);
    }

    public void align(double degrees) {
        aligned = degrees;
    }

    public void track(double[] lag) {
        this.lag = lag;
    }

    public void sense(V3 com, V3 up, boolean[] grounded) {
        this.com = com;
        this.gravity = up;
        this.grounded = grounded;
    }

    public V3 shift() {
        return shift;
    }

    public V3 stride(int i) {
        return new V3(st[i].ulx, 0, st[i].ulz);
    }

    public double support() {
        return live;
    }

    public char hold() {
        return hold;
    }

    public char expired() {
        char e = expired;
        expired = '0';
        return e;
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

    public double swingLeft(int i, double phase) {
        return swingLeft(phase);
    }

    public Out[] step(WalkCommand cmd, double dt) {
        this.dt = dt;
        double[] want = {clip(cmd.vx()), clip(cmd.vz()), clip(cmd.omega())};
        Out[] out = new Out[legs.length];
        if (want[0] == 0 && want[1] == 0 && want[2] == 0) {
            if (running || lang[0] != 0 || lang[1] != 0 || lang[2] != 0) reset();
            slide(ZERO);
            hold = '0';
            live = Double.NaN;
            for (int i = 0; i < legs.length; i++) out[i] = new Out(legs[i].stand().sub(shift), false, 0, legs[i].stand().sub(shift));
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
        for (int i = 0; i < legs.length; i++) leg(i, phase, h);
        shiftWeight();
        for (int i = 0; i < legs.length; i++) {
            State s = st[i];
            V3 t = legs[i].stand().add(new V3(s.px, s.lift, s.pz)).sub(shift);
            out[i] = new Out(t, s.prev < c.swing(), s.prev, legs[i].stand().add(new V3((legs[i].bias(s.ulx, s.ulz) - 0.5) * s.ulx, 0, (legs[i].bias(s.ulx, s.ulz) - 0.5) * s.ulz)).sub(shift));
        }
        phase = (phase + advance()) % 1;
        return out;
    }

    private double gap() {
        double g = 1;
        for (State s : st) g = Math.min(g, 1 - s.prev);
        return g;
    }

    private boolean lifted(int i, double ahead) {
        return (st[i].prev + ahead) % 1 < c.swing();
    }

    private boolean quiet(double ahead) {
        for (int i = 0; i < legs.length; i++)
            if (lifted(i, ahead)) return false;
        return true;
    }

    private V3[] supports(double ahead) {
        List<V3> on = new ArrayList<>();
        for (int i = 0; i < legs.length; i++)
            if (!lifted(i, ahead)) on.add(legs[i].stand().add(new V3(st[i].px, 0, st[i].pz)));
        return on.toArray(new V3[0]);
    }

    V3 weight(V3[] on) {
        if (com == null || on.length < 3 || gravity.y() < 0.5) return null;
        double y = 0;
        for (V3 f : on) y += f.y() / on.length;
        return com.sub(gravity.mul((com.y() - y) / gravity.y()));
    }

    double homeX(int i) {
        return 0;
    }

    double homeZ(int i) {
        return 0;
    }

    void slide(V3 goal) {
        for (int i = 0; i < legs.length; i++) {
            for (int k = 0; k < 16; k++) {
                double x = st[i].px - goal.x(), z = st[i].pz - goal.z();
                if (Math.hypot(x - homeX(i), z - homeZ(i)) <= 2 * legs[i].reachAt(x, z)) break;
                goal = goal.mul(0.8);
            }
        }
        V3 d = goal.sub(shift);
        double len = d.len(), max = Math.min(SHIFT_RATE, SHIFT_GAIN * len) * dt;
        shift = len > max ? shift.add(d.mul(max / len)) : goal;
    }

    private void shiftWeight() {
        V3[] on = supports(quiet(0) ? gap() + EDGE : 0);
        V3 at = weight(on), goal = ZERO;
        if (at != null && shiftMax > 0) {
            goal = PresetFitter.push(on, on.length, at, Math.max(INSET, tolerance + 0.1)).sub(at);
            if (goal.len() > shiftMax) goal = goal.mul(shiftMax / goal.len());
        }
        slide(goal);
        live = at == null ? Double.NaN : PresetFitter.edge(on, on.length, at.add(shift))[0];
    }

    private char blocker(double gap) {
        if (!quiet(gap - EDGE)) return '0';
        for (int i = 0; grounded != null && i < legs.length; i++)
            if (!lifted(i, gap + EDGE) && !grounded[i]) return 'c';
        V3[] on = supports(gap + EDGE);
        V3 at = weight(on);
        return at != null && PresetFitter.edge(on, on.length, at.add(shift))[0] < tolerance ? 'm' : '0';
    }

    private double advance() {
        double a = frozen ? 0 : pace * dt / c.cycle(), gap = gap();
        hold = '0';
        if (timeout <= 0 || a < gap) return a;
        char why = blocker(gap);
        if (why != '0' && waited < (why == 'c' ? contactWait : timeout)) {
            waited += dt;
            hold = why;
            return Math.max(0, gap - EDGE);
        }
        if (why != '0') expired = why;
        waited = 0;
        return a;
    }

    void motion(int a, double want, double dt) {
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

    void stride() {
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
            if (legs[i].ext != null) {
                double l = 2 * Math.sqrt(dd);
                double[] b = legs[i].bounds(ux[i] / l, uz[i] / l);
                k = Math.min(k, EXT_MARGIN * (b[0] + b[1]) / l);
                continue;
            }
            V3 a = legs[i].stand().sub(legs[i].center());
            double aa = a.dot(a), rr = Math.pow(legs[i].reachAt(dx, dz), 2), ad = Math.abs(a.x() * dx + a.z() * dz);
            k = Math.min(k, aa >= rr ? 0 : (-ad + Math.sqrt(ad * ad - dd * (aa - rr))) / dd);
        }
        if (k < 1)
            for (int i = 0; i < legs.length; i++) {
                ux[i] *= k;
                uz[i] *= k;
            }
    }

    private void leg(int i, double ph, double h) {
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
        double o = legs[i].bias(s.ulx, s.ulz), tx = (o - 0.5) * s.ulx, tz = (o - 0.5) * s.ulz, ex = (o + 0.5) * s.ulx, ez = (o + 0.5) * s.ulz;
        if (p < c.swing()) slew(s, i);
        V3 a = legs[i].stand().sub(legs[i].center());
        double r = legs[i].reachAt(s.ulx, s.ulz), k = Math.min(room(a.x() + tx, a.z() + tz, s.sx, s.sz, r), room(a.x() + ex, a.z() + ez, s.sx, s.sz, r));
        tx += k * s.sx;
        tz += k * s.sz;
        ex += k * s.sx;
        ez += k * s.sz;
        if (p < c.swing()) {
            swing(s, p / c.swing(), tx, tz, h);
        } else {
            double q = (p - c.swing()) / (1 - c.swing());
            s.px = tx + (ex - tx) * q;
            s.pz = tz + (ez - tz) * q;
            s.lift = 0;
        }
    }

    void swing(State s, double t, double tx, double tz, double h) {
        double q = tall ? clip((t - LIFT_HOLD) / (1 - LIFT_HOLD), 0, 1) : t, dur = tall ? (1 - LIFT_HOLD) * swingSec : swingSec;
        double q2 = q * q, q3 = q2 * q, q4 = q3 * q, q5 = q4 * q;
        double hp0 = 1 - 10 * q3 + 15 * q4 - 6 * q5, hv0 = q - 6 * q3 + 8 * q4 - 3 * q5;
        double hv1 = -4 * q3 + 7 * q4 - 3 * q5, hp1 = 10 * q3 - 15 * q4 + 6 * q5;
        double v1x = s.ulx / stanceSec, v1z = s.ulz / stanceSec;
        s.px = s.f0x * hp0 + s.v0x * dur * hv0 + v1x * dur * hv1 + tx * hp1;
        s.pz = s.f0z * hp0 + s.v0z * dur * hv0 + v1z * dur * hv1 + tz * hp1;
        double len = Math.hypot(tx - s.f0x, tz - s.f0z), sn = Math.sin(Math.PI * t), base = h * clip(len / c.liftFull(), 0, 1);
        s.lift = tall ? Math.max(base, LIFT_FLOOR * c.lift()) * fast(t / LIFT_RISE) * rise((1 - t) / LIFT_RISE) : base * sn * Math.sqrt(sn);
    }

    void slew(State s, int i) {
        double dx = aimX[i] - s.sx, dz = aimZ[i] - s.sz, d = Math.hypot(dx, dz), m = AIM_RATE * dt, k = d > m ? m / d : 1;
        s.sx += dx * k;
        s.sz += dz * k;
    }

    private static double fast(double x) {
        double t = 1 - clip(x, 0, 1);
        return 1 - t * t;
    }

    private static double rise(double x) {
        double t = clip(x, 0, 1);
        return t * t * (3 - 2 * t);
    }

    static double room(double ex, double ez, double sx, double sz, double r) {
        double ss = sx * sx + sz * sz, ee = ex * ex + ez * ez, b = ex * sx + ez * sz;
        if (ss < 1e-12) return 1;
        return ee >= r * r ? 0 : Math.min(1, (-b + Math.sqrt(b * b + ss * (r * r - ee))) / ss);
    }

    private void reset() {
        running = false;
        phase = 0;
        waited = 0;
        java.util.Arrays.fill(sign, 0);
        java.util.Arrays.fill(lang, 0);
        for (int i = 0; i < st.length; i++) st[i] = new State();
    }

    static double clip(double v) {
        return Double.isNaN(v) ? 0 : clip(v, -1, 1);
    }

    private static double clip(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
