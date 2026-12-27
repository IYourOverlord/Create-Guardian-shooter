package com.yourname.cbcautotarget.walker.core;

import com.yourname.cbcautotarget.walker.model.WalkCommand;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

public final class WalkGait {
    public record Hit(V3 at, V3 normal) {}

    public interface Ground {
        Hit cast(V3 from, V3 to);
    }

    public interface Room {
        boolean free(V3 origin, Quaterniond rot);

        default boolean leg(int i, double[] angles, V3 origin, Quaterniond rot, Hit spot) {
            return true;
        }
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
    private static final double SAME_FACE = 0.9;
    private static final double OVERHANG = -0.5;
    private static final double EDGE = 0.05;
    private static final double PROBE = 2.5;
    private static final double JOINT_RATE = 8;
    private static final double LOOK = 1.15;
    private static final double MAX_SQUARE = 0.6;
    private static final double TILT = 1.4;
    private static final double SQUEEZE = 0.1;
    private static final double MAX_SQUEEZE = 0.15;
    private static final double SWAY = 0.08;
    private static final double FLINCH = 0.2;
    private static final double FLINCH_RATE = 2.5;
    private static final double TUCK = 0.7;
    private static final double TUCK_AFTER = 2;
    private static final double WIDEN_AFTER = 2;
    private static final double[] LEADS = {1, 0.5, 0};
    private static final double[][] NEAR = {{0.5, 0}, {-0.5, 0}, {0, 0.5}, {0, -0.5}, {0.5, 0.5}, {0.5, -0.5}, {-0.5, 0.5}, {-0.5, -0.5}};

    private final LegKinematics[] kin;
    private final V3[] rest, home, foot, from, to, normal, toNormal;
    private final int[] group;
    private final double[][] q;
    private final double speed, maxStep, stride, turnRate;
    private final boolean tall;
    private final Quaterniond rot;
    private V3 origin, ctrl = new V3(0, 0, 0);
    private double heading, phase, stuck, spin, calm, hurt = 1;
    private boolean tucked;
    private int active = -1, last = 1, urgent = -1;
    private String stop = "", cause = "";

    public WalkGait(LegKinematics[] kin, V3[] home, int[] group, V3 origin, double heading, V3[] feet, double[][] angles, double speed, double maxStep) {
        this(kin, home, group, origin, new Quaterniond().rotationY(-heading), feet, ups(kin.length), angles, speed, maxStep);
        this.heading = heading;
    }

    public WalkGait(LegKinematics[] kin, V3[] home, int[] group, V3 origin, Quaterniondc rot, V3[] feet, V3[] normals, double[][] angles, double speed, double maxStep) {
        int n = kin.length;
        this.kin = kin;
        this.rest = home.clone();
        this.home = home.clone();
        this.group = group.clone();
        this.origin = origin;
        this.rot = new Quaterniond(rot);
        normal = normals.clone();
        toNormal = normals.clone();
        this.speed = speed;
        this.maxStep = maxStep;
        foot = feet.clone();
        from = feet.clone();
        to = feet.clone();
        q = angles.clone();
        double room = Double.MAX_VALUE, far = 1;
        for (int i = 0; i < n; i++) {
            double[] zero = angles[i];
            room = Math.min(room, LegKinematics.radius(kin[i], home[i], zero, 0));
            far = Math.max(far, Math.hypot(home[i].x(), home[i].z()));
        }
        stride = Math.max(MIN_STRIDE, Math.min(MAX_STRIDE, room));
        turnRate = speed / far;
        tall = -home[0].y() > far;
    }

    public V3 origin() {
        return origin;
    }

    public double heading() {
        return heading;
    }

    public Quaterniond rot() {
        return new Quaterniond(rot);
    }

    public V3 up() {
        return rotate(rot, UP);
    }

    public V3 body() {
        double sway = active < 0 ? 0 : SWAY * Math.sin(Math.PI * phase);
        return origin.add(up().mul(sway - FLINCH * Math.sin(Math.PI * hurt)));
    }

    public void flinch() {
        if (hurt >= 1) hurt = 0;
    }

    public boolean tucked() {
        return tucked;
    }

    public V3 normal(int i) {
        return normal[i];
    }

    public V3 targetNormal(int i) {
        return toNormal[i];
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

    public double maxStep() {
        return maxStep;
    }

    public List<Hit> supports() {
        List<Hit> all = new ArrayList<>();
        for (int i = 0; i < kin.length; i++) {
            if (!swinging(i)) all.add(new Hit(foot[i], normal[i]));
            else if (normal[i].dot(toNormal[i]) < SAME_FACE) all.add(new Hit(to[i], toNormal[i]));
        }
        return all;
    }

    // ponytail: a box is support if it does not stick out past the plane of any planted foot by more than the margin, so anything behind such a plane is ignored for legs, however far from that foot
    public static boolean support(V3 min, V3 max, List<Hit> supports, double margin) {
        for (Hit s : supports) {
            V3 n = s.normal();
            double top = Math.max(n.x() * min.x(), n.x() * max.x()) + Math.max(n.y() * min.y(), n.y() * max.y()) + Math.max(n.z() * min.z(), n.z() * max.z());
            if (top <= s.at().dot(n) + margin) return true;
        }
        return false;
    }

    public static V3 turn(V3 v, double heading) {
        return v.rotate(UP, -heading);
    }

    public static V3 rotate(Quaterniondc q, V3 v) {
        Vector3d r = q.transform(new Vector3d(v.x(), v.y(), v.z()));
        return new V3(r.x, r.y, r.z);
    }

    private static V3 local(V3 world, V3 origin, Quaterniondc rot) {
        return rotate(rot.conjugate(new Quaterniond()), world.sub(origin));
    }

    private static V3[] ups(int n) {
        V3[] ups = new V3[n];
        Arrays.fill(ups, UP);
        return ups;
    }

    public void step(WalkCommand cmd, double dt, Ground ground, Room room) {
        V3 want = new V3(clip(cmd.vx()), 0, clip(cmd.vz())), diff = want.sub(ctrl);
        double most = RAMP * dt;
        ctrl = diff.len() <= most ? want : ctrl.add(diff.mul(most / diff.len()));
        double turn = clip(cmd.omega()), dSpin = Math.max(-most, Math.min(most, turn - spin));
        spin += dSpin;
        V3 v = ctrl.mul(speed / Math.max(1, ctrl.len()));
        double omega = spin == 0 && v.len() > 0 ? squaring(dt) : spin * turnRate, fastest = 0;
        for (V3 h : home) fastest = Math.max(fastest, v.add(new V3(-h.z(), 0, h.x()).mul(omega)).len());
        if (fastest > speed) {
            v = v.mul(speed / fastest);
            omega *= speed / fastest;
            fastest = speed;
        }
        double rate = Math.max(MIN_RATE, fastest / stride);
        move(v, omega, fastest, dt, room);
        if (active < 0) start(v, omega, fastest, rate, ground, room);
        if (active >= 0) swing(v, omega, fastest, rate, ground, room, dt);
        posture(dt, room);
        hurt = Math.min(1, hurt + FLINCH_RATE * dt);
        for (int i = 0; i < kin.length; i++) follow(i, dt);
    }

    // ponytail: one fixed tuck for legs only, so a gap narrower than the tucked stance or the hull still stops the walker; upgrade path is a tuck depth fitted to the gap
    private void posture(double dt, Room room) {
        calm = stuck == 0 ? calm + dt : 0;
        if (!tucked && stuck > TUCK_AFTER && cause.equals("obstacle ahead")) tuck(true);
        else if (tucked && calm > WIDEN_AFTER && roomy(room)) tuck(false);
    }

    private boolean roomy(Room room) {
        V3 up = up();
        for (int i = 0; i < kin.length; i++) {
            V3 wide = origin.add(rotate(rot, rest[i]));
            LegKinematics.Solution s = kin[i].solve(rest[i], new V3(0, 1, 0), q[i]);
            if (!s.reached() || !room.leg(i, s.angles(), origin, rot, new Hit(wide, up))) return false;
        }
        return true;
    }

    private void tuck(boolean in) {
        tucked = in;
        calm = 0;
        if (in) stuck = 0;
        double k = in ? TUCK : 1;
        for (int i = 0; i < kin.length; i++) home[i] = new V3(rest[i].x() * k, rest[i].y(), rest[i].z() * k);
    }

    // ponytail: joint speed is capped so an IK branch flip at a corner sweeps instead of teleporting a leg, the foot lags its target meanwhile; upgrade path is planning the swing in joint space
    private void follow(int i, double dt) {
        LegKinematics.Solution s = kin[i].solve(local(foot[i], body(), rot), local(normal[i], new V3(0, 0, 0), rot), q[i]);
        if (!s.reached() && swinging(i)) return;
        double[] next = q[i].clone();
        double most = JOINT_RATE * dt;
        for (int j = 0; j < next.length; j++) next[j] += Math.max(-most, Math.min(most, s.angles()[j] - next[j]));
        q[i] = next;
    }

    private void move(V3 v, double omega, double fastest, double dt, Room room) {
        V3 up = up();
        double[] heights = new double[kin.length];
        for (int i = 0; i < kin.length; i++) heights[i] = (swinging(i) ? to[i] : foot[i]).sub(origin).dot(up) - home[i].y();
        V3 lift = tall ? standOff(dt) : up.mul(Math.max(-CLIMB * dt, Math.min(CLIMB * dt, CarryPose.median(heights))) * speed);
        urgent = -1;
        V3 step = rotate(rot, v).mul(dt);
        Quaterniond yawed = rot().rotateY(-omega * dt), tilted = tilt(yawed, dt);
        boolean moved = false;
        for (int c = -1; c < kin.length && !moved; c++) {
            V3 along = c < 0 ? step : step.sub(normal[c].mul(Math.min(0, step.dot(normal[c]))));
            if (c >= 0 && along.sub(step).len() < 1e-9) continue;
            V3 flat = origin.add(along);
            for (Quaterniond frame : tilted == null ? new Quaterniond[]{yawed} : new Quaterniond[]{tilted, yawed}) {
                V3 at = fits(flat.add(lift), frame, room) ? flat.add(lift) : fits(flat, frame, room) ? flat : null;
                if (at == null) continue;
                origin = at;
                rot.set(frame);
                heading += omega * dt;
                moved = true;
                break;
            }
        }
        if (!moved) {
            if (tilted != null) {
                Quaterniond level = tilt(rot, dt);
                if (level != null && fits(origin.add(lift), level, room)) {
                    rot.set(level);
                    moved = true;
                }
            }
            if (fits(origin.add(lift), rot, room)) origin = origin.add(lift);
        }
        stuck = moved || fastest == 0 ? 0 : stuck + dt;
        if (stuck == 0) stop = "";
        else if (stuck > STUCK) stop = cause;
    }

    // ponytail: approaches within 34 degrees of square are turned to square while the feet span two faces; steeper ones are left as they are and may stall on the edge
    private double squaring(double dt) {
        for (int i = 1; i < kin.length; i++) {
            if (normal[i].dot(normal[0]) > SAME_FACE) continue;
            V3 up = up(), edge = normal[0].cross(normal[i]).across(up).unit(), right = rotate(rot, new V3(0, 0, 1));
            double off = Math.IEEEremainder(Math.atan2(up.dot(right.cross(edge)), right.dot(edge)), Math.PI / 2);
            return Math.abs(off) > MAX_SQUARE ? 0 : Math.max(-turnRate, Math.min(turnRate, -off / dt));
        }
        return 0;
    }

    // ponytail: tall rigs keep standing height from each face and cut convex edges along the chamfer a+b=height, drawing closer while blocked; TILT, SQUEEZE and MAX_SQUEEZE are tuned on rk2 in simulation, upgrade path is planning the hull path from leg reach
    private V3 standOff(double dt) {
        V3[] face = new V3[kin.length], at = new V3[kin.length];
        double[] height = new double[kin.length], want = new double[kin.length];
        int faces = 0;
        for (int i = 0; i < kin.length; i++) {
            V3 n = swinging(i) ? toNormal[i] : normal[i];
            boolean seen = false;
            for (int f = 0; f < faces; f++) seen |= face[f].dot(n) != 0;
            if (seen) continue;
            double[] heights = new double[kin.length], wants = new double[kin.length];
            int count = 0;
            for (int k = 0; k < kin.length; k++)
                if ((swinging(k) ? toNormal[k] : normal[k]).dot(n) > SAME_FACE) {
                    heights[count] = origin.sub(swinging(k) ? to[k] : foot[k]).dot(n);
                    wants[count++] = -home[k].y();
                }
            face[faces] = n;
            at[faces] = swinging(i) ? to[i] : foot[i];
            height[faces] = CarryPose.median(Arrays.copyOf(heights, count));
            want[faces++] = CarryPose.median(Arrays.copyOf(wants, count));
        }
        V3 push = new V3(0, 0, 0);
        boolean[] done = new boolean[faces];
        for (int i = 0; i < faces; i++)
            for (int k = i + 1; k < faces; k++) {
                if (done[i] || done[k] || at[k].sub(at[i]).dot(face[i]) > -EDGE || at[i].sub(at[k]).dot(face[k]) > -EDGE) continue;
                double a = Math.max(0, height[i]), b = Math.max(0, height[k]), r = a + b;
                if (r < EDGE) continue;
                push = push.add(face[i].mul(a).add(face[k].mul(b)).mul(((want[i] + want[k]) / 2 * (1 - Math.min(MAX_SQUEEZE, stuck * SQUEEZE)) - r) / r));
                done[i] = done[k] = true;
            }
        for (int i = 0; i < faces; i++)
            if (!done[i]) push = push.add(face[i].mul(want[i] - height[i]));
        double most = CLIMB * speed * dt, len = push.len();
        return len > most ? push.mul(most / len) : push;
    }

    private Quaterniond tilt(Quaterniondc frame, double dt) {
        V3 sum = new V3(0, 0, 0);
        double k = active < 0 ? 0 : phase;
        for (int i = 0; i < kin.length; i++)
            sum = sum.add(swinging(i) ? normal[i].mul(1 - k).add(toNormal[i].mul(k)) : normal[i]);
        V3 up = rotate(frame, UP), want = sum.unit(), axis = up.cross(want);
        double sin = axis.len();
        if (sin < 1e-6) return null;
        axis = axis.mul(1 / sin);
        double angle = Math.min(Math.atan2(sin, up.dot(want)), turnRate * (tall ? TILT : 1) * dt);
        return new Quaterniond().rotationAxis(angle, axis.x(), axis.y(), axis.z()).mul(frame).normalize();
    }

    private boolean fits(V3 at, Quaterniond frame, Room room) {
        for (int i = 0; i < kin.length; i++) {
            if (swinging(i)) continue;
            V3 was = local(foot[i], origin, rot), will = local(foot[i], at, frame);
            V3 wasUp = local(normal[i], new V3(0, 0, 0), rot), willUp = local(normal[i], new V3(0, 0, 0), frame);
            boolean stretched = flat(will, home[i]) > stride && flat(will, home[i]) > flat(was, home[i]) + 1e-9;
            if (stretched || !kin[i].reaches(will, willUp, q[i]) && kin[i].reaches(was, wasUp, q[i])) {
                urgent = group[i];
                cause = "leg cannot reach, nowhere to step";
                return false;
            }
        }
        if (!room.free(at, frame)) {
            cause = "obstacle ahead";
            return false;
        }
        return true;
    }

    private Hit spot(int i, V3 v, double omega, double fastest, double lead, Ground ground, Room room) {
        double ahead = fastest > 0 ? lead + 0.5 * stride / fastest : 0;
        for (double share : LEADS) {
            double s = ahead * share;
            V3 at = origin.add(rotate(rot().rotateY(-omega * s / 2), v).mul(s));
            Hit found = probe(i, home[i], at, rot().rotateY(-omega * s), ground, room);
            if (found != null) return found;
        }
        for (double[] near : NEAR) {
            Hit found = probe(i, home[i].add(new V3(near[0] * stride, 0, near[1] * stride)), origin, rot, ground, room);
            if (found != null) return found;
        }
        return null;
    }

    // ponytail: three straight rays (ahead, down, back under) at a fixed 2.5 block depth find one corner per step; a ledge between max_step and 2.5 blocks stops the walker, and two corners within one stride are missed, upgrade path is a walk along the surface mesh
    private Hit surface(V3 offset, V3 body, Quaterniond frame, Ground ground) {
        double lift = PROBE + 0.01;
        V3 up = rotate(frame, UP);
        V3 middle = body.add(up.mul(offset.y() + lift));
        V3 over = body.add(rotate(frame, offset.add(new V3(0, lift, 0))));
        double far = tall ? Math.max(1, LOOK * -offset.y() / Math.hypot(offset.x(), offset.z())) : 1;
        Hit wall = ground.cast(middle, middle.add(over.sub(middle).mul(far)));
        if (wall != null) return unfold(wall, up.mul(Math.max(EDGE, middle.add(over.sub(middle).mul(far)).sub(wall.at()).len()) - lift), lift, ground);
        V3 under = over.sub(up.mul(2 * lift));
        Hit floor = ground.cast(over, under);
        if (floor != null) return floor;
        Hit side = ground.cast(under, middle.sub(up.mul(2 * lift)));
        return side == null ? null : unfold(side, up.mul(lift - Math.max(EDGE, under.sub(side.at()).len())), lift, ground);
    }

    private static Hit unfold(Hit face, V3 shift, double depth, Ground ground) {
        V3 q = face.at().add(shift), out = face.normal().mul(depth);
        Hit moved = ground.cast(q.add(out), q.sub(out));
        return moved == null ? face : moved;
    }

    private Hit probe(int i, V3 offset, V3 body, Quaterniond frame, Ground ground, Room room) {
        Hit hit = surface(offset, body, frame, ground);
        if (hit == null || hit.normal().dot(rotate(frame, UP)) < OVERHANG || hit.normal().y() < OVERHANG) return null;
        boolean same = hit.normal().dot(normal[i]) > SAME_FACE;
        double rise = hit.at().sub(from[i]).dot(hit.normal());
        if (same && Math.abs(rise) > maxStep) return null;
        V3 up = local(hit.normal(), new V3(0, 0, 0), frame);
        for (V3 base : same ? new V3[]{body, body.add(hit.normal().mul(rise))} : new V3[]{body}) {
            V3 target = local(hit.at(), base, frame);
            if (kin[i].reaches(target, up, q[i]))
                return room.leg(i, kin[i].solve(target, up, q[i]).angles(), base, frame, hit) ? hit : null;
        }
        return null;
    }

    private void start(V3 v, double omega, double fastest, double rate, Ground ground, Room room) {
        Hit[] spots = new Hit[kin.length];
        double[] need = new double[2];
        for (int i = 0; i < kin.length; i++) {
            from[i] = foot[i];
            spots[i] = spot(i, v, omega, fastest, 1 / rate, ground, room);
            if (spots[i] != null) need[group[i]] = Math.max(need[group[i]], spots[i].at().sub(foot[i]).len());
        }
        int next = urgent >= 0 && need[urgent] > DEAD ? urgent : need[1 - last] > DEAD ? 1 - last : need[last] > DEAD ? last : -1;
        if (next < 0) return;
        active = next;
        phase = 0;
        for (int i = 0; i < kin.length; i++)
            if (group[i] == next) {
                to[i] = spots[i] == null ? foot[i] : spots[i].at();
                toNormal[i] = spots[i] == null ? normal[i] : spots[i].normal();
            }
    }

    // ponytail: the arc probes ground only under the foot itself, so a block edge lifts it but a low overhang between the spots is still passed through; upgrade path is a swept volume along the arc
    private void swing(V3 v, double omega, double fastest, double rate, Ground ground, Room room, double dt) {
        phase = Math.min(1, phase + rate * dt);
        double k = phase * phase * (3 - 2 * phase);
        for (int i = 0; i < kin.length; i++) {
            if (!swinging(i)) continue;
            if (phase < RETARGET_UNTIL) {
                Hit want = spot(i, v, omega, fastest, (1 - phase) / rate, ground, room);
                if (want != null && want.normal().dot(toNormal[i]) > SAME_FACE) {
                    V3 d = want.at().sub(to[i]), out = toNormal[i].mul(maxStep + 0.01);
                    double len = d.len(), max = RETARGET_SPEED * dt;
                    V3 near = len > max ? to[i].add(d.mul(max / len)) : want.at();
                    Hit hit = ground.cast(near.add(out), near.sub(out));
                    if (hit != null && (normal[i].dot(toNormal[i]) < SAME_FACE || Math.abs(hit.at().sub(from[i]).dot(hit.normal())) <= maxStep))
                        to[i] = hit.at();
                }
            }
            V3 d = to[i].sub(from[i]), out = normal[i].add(toNormal[i]).unit();
            double clear = normal[i].dot(toNormal[i]) > SAME_FACE ? Math.abs(d.dot(normal[i]))
                    : Math.max(0, toNormal[i].mul(d.dot(toNormal[i])).sub(d.mul(0.5)).dot(out));
            double arc = 4 * phase * (1 - phase) * (LIFT + clear);
            V3 at = phase >= 1 ? to[i] : from[i].add(d.mul(k)).add(out.mul(arc));
            Hit floor = phase >= 1 ? null : ground.cast(at.add(out.mul(maxStep + 0.5)), at);
            foot[i] = floor != null && floor.at().sub(from[i]).dot(floor.normal()) <= maxStep ? floor.at() : at;
            if (phase >= 1) normal[i] = toNormal[i];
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
