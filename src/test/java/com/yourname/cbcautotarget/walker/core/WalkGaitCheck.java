package com.yourname.cbcautotarget.walker.core;

import com.yourname.cbcautotarget.walker.model.JointSpec;
import com.yourname.cbcautotarget.walker.model.LegSlot;
import com.yourname.cbcautotarget.walker.model.LegSpec;
import com.yourname.cbcautotarget.walker.model.Side;
import com.yourname.cbcautotarget.walker.model.WalkCommand;
import java.util.List;
import java.util.function.Predicate;
import org.joml.Quaterniond;

public class WalkGaitCheck {
    private static final double DT = 0.025;
    private static final double FLOOR_EPS = 0.02;
    private static final double MAX_JOINT_STEP = 0.6;
    private static final int MAX_STALL = 4;
    private static final int[][] CORNERS = {{1, -1}, {1, 1}, {-1, -1}, {-1, 1}};
    static final int[] GROUPS = {0, 1, 1, 0};
    static final LegKinematics[] KIN = new LegKinematics[4];
    static final V3[] HOME = new V3[4];

    public static void main(String[] args) {
        rig();
        checks();
    }

    static void rig() {
        for (int i = 0; i < 4; i++) {
            V3 out = new V3(CORNERS[i][0], 0, CORNERS[i][1]).unit();
            V3 axis = new V3(-out.z(), 0, out.x()), up = new V3(0, 1, 0);
            V3 hip = new V3(CORNERS[i][0] * 1.5, 0, CORNERS[i][1] * 1.5);
            V3 pitch = hip.add(out), knee = pitch.add(out.mul(1.8)).add(up.mul(1.5));
            V3 tip = knee.add(out.mul(0.8)).sub(up.mul(4));
            List<JointSpec> joints = List.of(new JointSpec(1, up, hip, 0, -2.4, 2.4, 0),
                    new JointSpec(2, axis, pitch, 0, -2.4, 2.4, 0), new JointSpec(3, axis, knee, 0, -2.4, 2.4, 0));
            KIN[i] = new LegKinematics(new LegSpec(new LegSlot(i % 2 == 0 ? Side.LEFT : Side.RIGHT, i / 2 + 1), hip, joints, tip, List.of(1.0, 2.3, 4.1), up));
            HOME[i] = tip;
        }
    }

    private static void checks() {
        LegKinematics.Pose far = KIN[0].fk(new double[]{-2, 0, 0});
        LegKinematics.Solution across = KIN[0].solve(far.tip(), far.sole(), new double[]{2, 0, 0});
        assert KIN[0].fk(across.angles()).tip().sub(far.tip()).len() < 0.05 : "joint stuck at stop";

        WalkGait.Ground flat = heights((x, y, z) -> 0);

        WalkGait g = run(new WalkCommand(0, 0, 0), flat, 5);
        assert g.origin().x() == 0 && g.origin().z() == 0 : "moved without a command";

        g = run(new WalkCommand(1, 0, 0), flat, 20);
        assert g.origin().x() > 16 && Math.abs(g.origin().z()) < 1e-6 && g.stop().isEmpty() : "straight " + g.origin() + g.stop();

        V3 mark = g.origin();
        double markHeading = g.heading(), markY = g.origin().y();
        steps(g, WalkCommand.ZERO, flat, 5, true);
        assert Math.hypot(g.origin().x() - mark.x(), g.origin().z() - mark.z()) < 0.5 : "stop drift " + g.origin().sub(mark);
        assert Math.abs(g.heading() - markHeading) < 0.05 && Math.abs(g.origin().y() - markY) < 0.05 : "stop turn or sink";
        for (int i = 0; i < 4; i++) {
            V3 nominal = g.origin().add(WalkGait.turn(HOME[i], g.heading()));
            assert !g.swinging(i) && Math.hypot(g.foot(i).x() - nominal.x(), g.foot(i).z() - nominal.z()) < 0.2 : "stop settle " + i;
        }

        g = run(new WalkCommand(-1, 0, 0), flat, 20);
        assert g.origin().x() < -16 && Math.abs(g.origin().z()) < 1e-6 && g.stop().isEmpty() : "backward " + g.origin() + g.stop();

        g = run(new WalkCommand(0, 1, 0), flat, 20);
        assert g.origin().z() > 16 && g.stop().isEmpty() : "strafe right " + g.origin() + g.stop();

        g = run(new WalkCommand(0, -1, 0), flat, 20);
        assert g.origin().z() < -16 && g.stop().isEmpty() : "strafe left " + g.origin() + g.stop();

        g = run(new WalkCommand(1, 0, 0.5), flat, 20);
        assert Math.abs(g.heading()) > 1 && Math.hypot(g.origin().x(), g.origin().z()) > 5 && g.stop().isEmpty() : "arc " + g.heading() + g.origin() + g.stop();

        g = run(new WalkCommand(0, 0, 1), flat, 40);
        assert g.heading() > 2 * Math.PI && Math.hypot(g.origin().x(), g.origin().z()) < 1e-6 && g.stop().isEmpty() : "turn " + g.heading() + g.stop();

        g = run(new WalkCommand(1, 0, 0), heights((x, y, z) -> Math.max(0, Math.min(4, Math.floor((x - 6) / 4) + 1))), 40);
        assert g.origin().x() > 25 : "stairs " + g.origin() + g.stop();
        assert Math.abs(g.origin().y() - (4 - HOME[0].y())) < 0.1 : "height " + g.origin();

        g = new WalkGait(KIN, HOME, GROUPS, new V3(0, -HOME[0].y(), 0), 0, homeFeet(), new double[4][3], 1, 2);
        double baseY = g.origin().y();
        double top = steps(g, new WalkCommand(1, 1, 0), heights((x, y, z) -> ramp(x)), 78, true);
        assert top - baseY > 3.5 : "angled stairs up " + top + " base " + baseY;
        assert Math.abs(g.origin().y() - baseY) < 0.5 && g.stop().isEmpty() : "angled stairs down " + g.origin() + g.stop();

        WalkGait.Room fence = new WalkGait.Room() {
            @Override
            public boolean free(V3 origin, Quaterniond rot) {
                return true;
            }

            @Override
            public boolean leg(int i, double[] angles, V3 origin, Quaterniond rot, WalkGait.Hit spot) {
                return origin.add(WalkGait.rotate(rot, KIN[i].fk(angles).tip())).x() <= 10;
            }
        };
        g = run(new WalkCommand(1, 0, 0), flat, fence, 30, false);
        for (int i = 0; i < 4; i++) assert g.foot(i).x() <= 10.05 : "foot stepped past the fence " + g.foot(i);
        assert g.origin().x() > 2 && !g.stop().isEmpty() : "fence " + g.origin() + " " + g.stop();

        steps(g, WalkCommand.ZERO, flat, 6, true);
        for (int i = 0; i < 4; i++) {
            V3 nominal = g.origin().add(WalkGait.turn(HOME[i], g.heading()));
            assert !g.swinging(i) && Math.hypot(g.foot(i).x() - nominal.x(), g.foot(i).z() - nominal.z()) < 0.2 : "settle " + i;
        }
        Predicate<V3> wallAndRoof = p -> p.y() < 0 || p.x() > 10 && p.y() < 10;
        Predicate<V3> ledge = p -> p.y() < -10 || p.y() < 0 && p.x() < 10;
        for (double maxStep : new double[]{1, 2, 3}) {
            roundTrip(wallAndRoof, maxStep, 12.5);
            roundTrip(ledge, maxStep, -7.5);
        }

        for (double head : new double[]{0.2, -0.4, 0.5}) {
            V3[] feet = new V3[4];
            V3 o = new V3(0, -HOME[0].y(), 0);
            for (int i = 0; i < 4; i++) feet[i] = o.add(WalkGait.turn(HOME[i], head));
            g = new WalkGait(KIN, HOME, GROUPS, o, head, feet, new double[4][3], 1, 2);
            drive(g, new WalkCommand(1, 0, 0), march(wallAndRoof), wallAndRoof, 60);
            assert g.up().y() > 0.99 && g.origin().y() > 12 : "off-axis " + head + g.up() + g.origin() + g.stop();
        }

        Predicate<V3> step = p -> p.y() < 0 || p.x() > 10 && p.y() < 2;
        g = fresh(1);
        drive(g, new WalkCommand(1, 0, 0), march(step), step, 30);
        assert g.origin().x() < 9 && !g.stop().isEmpty() : "low ledge " + g.origin() + g.stop();
        double stuckAt = g.origin().x();
        drive(g, new WalkCommand(-1, 0, 0), march(step), step, 6);
        assert g.origin().x() < stuckAt - 3 && g.stop().isEmpty() : "back off " + g.origin() + g.stop();

        g = fresh(2);
        WalkGait.Ground tall = march(p -> p.y() < 0 || p.x() > 10);
        drive(g, new WalkCommand(1, 0, 0), tall, p -> p.y() < 0 || p.x() > 10, 30);
        assert g.up().x() < -0.99 && g.origin().y() > 8 : "not on the wall " + g.up() + g.origin();
        V3 mark2 = g.origin();
        drive(g, new WalkCommand(0, 1, 0), tall, p -> p.y() < 0 || p.x() > 10, 8);
        assert Math.abs(g.origin().z() - mark2.z()) > 4 && Math.abs(g.origin().x() - mark2.x()) < 0.2 : "strafe on the wall " + mark2 + g.origin() + g.stop();
        drive(g, new WalkCommand(0, 0, 1), tall, p -> p.y() < 0 || p.x() > 10, 40);
        assert g.up().x() < -0.99 && g.stop().isEmpty() : "turn on the wall " + g.up() + g.stop();
        tallRigClimbs();
        System.out.println("WalkGaitCheck ok");
    }

    static List<LegSpec> rk2() {
        return List.of(
            new LegSpec(new LegSlot(Side.LEFT, 1), new V3(1.0000, -3.0000, -1.0000), List.of(new JointSpec(1, new V3(0.0000, -1.0000, 0.0000), new V3(1.0000, -3.0000, -1.0000), -0.8835, -2.4, 2.4, 0), new JointSpec(2, new V3(0.7730, -0.0000, 0.6344), new V3(0.9985, -4.0002, -0.9982), 1.8356, -2.4, 2.4, 0), new JointSpec(3, new V3(0.7730, -0.0000, 0.6344), new V3(2.8366, -3.2220, -3.2377), -1.8676, -2.4, 2.4, 0)), new V3(2.7821, -5.7207, -3.1713), List.of(1.0, 3.0, 2.5), new V3(0.0218, 0.9994, -0.0265)),
            new LegSpec(new LegSlot(Side.LEFT, 2), new V3(-1.0000, -3.0000, -1.0000), List.of(new JointSpec(1, new V3(0.0000, -1.0000, -0.0000), new V3(-1.0000, -3.0000, -1.0000), 0.7747, -2.4, 2.4, 0), new JointSpec(2, new V3(-0.6995, 0.0000, 0.7146), new V3(-1.0000, -4.0000, -1.0000), -1.8304, -2.4, 2.4, 0), new JointSpec(3, new V3(-0.6997, 0.0003, 0.7144), new V3(-3.0713, -3.2292, -3.0287), 1.7485, -2.4, 2.4, 0)), new V3(-3.2179, -5.7207, -3.1713), List.of(1.0, 3.0, 2.5), new V3(0.0586, 0.9966, 0.0571)),
            new LegSpec(new LegSlot(Side.RIGHT, 1), new V3(1.0000, -3.0000, 1.0000), List.of(new JointSpec(1, new V3(0.0000, -1.0000, 0.0000), new V3(1.0000, -3.0000, 1.0000), 0.9176, -2.4, 2.4, 0), new JointSpec(2, new V3(-0.7941, -0.0001, 0.6078), new V3(1.0008, -3.9996, 1.0008), 1.8315, -2.4, 2.4, 0), new JointSpec(3, new V3(-0.7941, -0.0001, 0.6077), new V3(2.7616, -3.2213, 3.3017), -1.8196, -2.4, 2.4, 0)), new V3(2.7821, -5.7207, 3.3287), List.of(1.0, 3.0, 2.5), new V3(-0.0083, 0.9999, -0.0108)),
            new LegSpec(new LegSlot(Side.RIGHT, 2), new V3(-1.0000, -3.0000, 1.0000), List.of(new JointSpec(1, new V3(0.0000, -1.0000, -0.0000), new V3(-1.0000, -3.0000, 1.0000), -0.8098, -2.4, 2.4, 0), new JointSpec(2, new V3(0.7241, -0.0000, 0.6897), new V3(-0.9981, -4.0003, 0.9980), -1.8295, -2.4, 2.4, 0), new JointSpec(3, new V3(0.7241, -0.0000, 0.6897), new V3(-2.9996, -3.2406, 3.0995), 1.6999, -2.4, 2.4, 0)), new V3(-3.2179, -5.7207, 3.3287), List.of(1.0, 3.0, 2.5), new V3(0.0873, 0.9920, -0.0916)));
    }

    private static void tallRigClimbs() {
        List<LegSpec> rk2 = rk2();
        WalkGait g = tall(rk2);
        WalkGait.Ground ground = march(p -> p.y() < 0 || p.x() > 10);
        for (int n = 0; n < 20 / DT; n++) g.step(new WalkCommand(1, 0, 0), DT, ground, (at, rot) -> true);
        assert g.up().x() < -0.99 && g.origin().y() > 10 && g.stop().isEmpty() : "tall rig stuck in the corner " + g.up() + g.origin() + g.stop();
        double lowest = g.origin().y();
        for (int n = 0; n < 40 / DT; n++) {
            g.step(new WalkCommand(-1, 0, 0), DT, ground, (at, rot) -> true);
            lowest = Math.min(lowest, g.origin().y());
        }
        assert g.up().y() > 0.99 && lowest > 4.5 && g.stop().isEmpty() : "tall rig sank on the way down " + lowest + g.up() + g.stop();
            for (int height : new int[]{10, 11, 20}) {
            for (int edge = 10; edge <= 11; edge++) {
                int h = height, x = edge;
                overEdge(rk2, p -> p.y() < 0 || p.x() > x && p.y() < h, h);
                overEdge(rk2, p -> p.y() < -h || p.y() < 0 && p.x() < x, -h);
            }
        }
    }

    private static void overEdge(List<LegSpec> rig, Predicate<V3> solid, int height) {
        WalkGait g = tall(rig);
        double stand = -rig.get(0).tip().y();
        WalkGait.Ground ground = march(solid);
        for (int n = 0; n < 80 / DT; n++) g.step(new WalkCommand(1, 0, 0), DT, ground, (at, rot) -> true);
        assert g.up().y() > 0.99 && g.origin().x() > 25 && Math.abs(g.origin().y() - height - stand) < 0.4 : "tall rig stuck on the edge " + height + g.up() + g.origin() + g.stop();
        for (int n = 0; n < 110 / DT; n++) g.step(new WalkCommand(-1, 0, 0), DT, ground, (at, rot) -> true);
        assert g.up().y() > 0.99 && g.origin().x() < 0 && Math.abs(g.origin().y() - stand) < 0.4 : "tall rig stuck coming back " + height + g.up() + g.origin() + g.stop();
    }

    static WalkGait tall(List<LegSpec> rig) {
        LegKinematics[] kin = new LegKinematics[4];
        V3[] home = new V3[4], feet = new V3[4];
        double[][] q = new double[4][];
        V3 o = new V3(0, -rig.get(0).tip().y(), 0);
        for (int i = 0; i < 4; i++) {
            kin[i] = new LegKinematics(rig.get(i));
            home[i] = rig.get(i).tip();
            feet[i] = o.add(home[i]);
            q[i] = rig.get(i).joints().stream().mapToDouble(JointSpec::zeroAngle).toArray();
        }
        return new WalkGait(kin, home, GROUPS, o, 0, feet, q, 1, 2);
    }

    static WalkGait fresh(double maxStep) {
        return new WalkGait(KIN, HOME, GROUPS, new V3(0, -HOME[0].y(), 0), 0, homeFeet(), new double[4][3], 1, maxStep);
    }

    private static void roundTrip(Predicate<V3> solid, double maxStep, double height) {
        WalkGait g = fresh(maxStep);
        drive(g, new WalkCommand(1, 0, 0), march(solid), solid, 60);
        assert g.up().y() > 0.99 && g.origin().x() > 20 && Math.abs(g.origin().y() - height) < 0.3 : "there " + maxStep + " " + g.up() + g.origin() + g.stop();
        drive(g, new WalkCommand(-1, 0, 0), march(solid), solid, 90);
        assert g.up().y() > 0.99 && g.origin().x() < 0 && Math.abs(g.origin().y() - 2.5) < 0.3 : "back " + maxStep + " " + g.up() + g.origin() + g.stop();
    }

    private static void drive(WalkGait g, WalkCommand cmd, WalkGait.Ground ground, Predicate<V3> solid, double seconds) {
        for (int n = 0; n < seconds / DT; n++) {
            V3[] was = {g.foot(0), g.foot(1), g.foot(2), g.foot(3)};
            boolean[] air = {g.swinging(0), g.swinging(1), g.swinging(2), g.swinging(3)};
            Quaterniond rot = g.rot();
            double[][] q = {g.angles(0).clone(), g.angles(1).clone(), g.angles(2).clone(), g.angles(3).clone()};
            double[] now = new double[4];
            for (int i = 0; i < 4; i++) now[i] = sunk(g, i, q[i], g.origin(), rot, solid);
            g.step(cmd, DT, ground, new WalkGait.Room() {
                @Override
                public boolean free(V3 at, Quaterniond frame) {
                    for (double x = -1.45; x < 1.5; x += 1.45)
                        for (double y = -0.45; y < 0.5; y += 0.9)
                            for (double z = -1.45; z < 1.5; z += 1.45)
                                if (solid.test(at.add(WalkGait.rotate(frame, new V3(x, y, z))))) return false;
                    for (int i = 0; i < 4; i++) if (sunk(g, i, q[i], at, frame, solid) > now[i]) return false;
                    return true;
                }
            });
            double turned = 2 * Math.acos(Math.min(1, Math.abs(rot.dot(g.rot()))));
            assert turned < 0.02 : "frame jumped " + turned;
            int up = 0;
            for (int i = 0; i < 4; i++) {
                if (g.swinging(i)) up++;
                else if (!air[i]) assert g.foot(i).equals(was[i]) : "a planted foot slid";
                for (int j = 0; j < 3; j++) {
                    double jump = Math.abs(LegKinematics.wrap(g.angles(i)[j] - q[i][j]));
                    assert jump <= MAX_JOINT_STEP : "leg " + i + " joint " + j + " jumped " + jump;
                }
            }
            assert up <= 2 : "too many legs in the air";
        }
    }

    private static double sunk(WalkGait g, int leg, double[] q, V3 at, Quaterniond frame, Predicate<V3> solid) {
        LegKinematics.Pose pose = KIN[leg].fk(q);
        List<WalkGait.Hit> supports = g.supports();
        int n = 0;
        for (int j = 0; j < 3; j++) {
            V3 a = pose.points()[j], b = j < 2 ? pose.points()[j + 1] : pose.tip();
            for (int k = 0; k <= 8; k++) {
                V3 p = at.add(WalkGait.rotate(frame, a.add(b.sub(a).mul(k / 8.0))));
                V3 min = new V3(Math.floor(p.x()), Math.floor(p.y()), Math.floor(p.z()));
                if (solid.test(p) && !WalkGait.support(min, min.add(new V3(1, 1, 1)), supports, g.maxStep() + 0.05)) n++;
            }
        }
        return n;
    }

    private interface Height {
        double at(double x, double y, double z);
    }

    private static WalkGait.Ground heights(Height h) {
        return march(p -> p.y() < h.at(p.x(), p.y(), p.z()) - 1e-9);
    }

    static WalkGait.Ground march(Predicate<V3> solid) {
        return (from, to) -> {
            if (solid.test(from)) return null;
            V3 d = to.sub(from);
            int n = (int) Math.ceil(d.len() / 0.05);
            V3 air = from;
            for (int i = 1; i <= n; i++) {
                V3 p = from.add(d.mul((double) i / n));
                if (!solid.test(p)) {
                    air = p;
                    continue;
                }
                for (int b = 0; b < 30; b++) {
                    V3 m = air.add(p).mul(0.5);
                    if (solid.test(m)) p = m;
                    else air = m;
                }
                V3 step = p.sub(air);
                for (V3 axis : new V3[]{new V3(1, 0, 0), new V3(0, 1, 0), new V3(0, 0, 1)}) {
                    V3 only = air.add(axis.mul(step.dot(axis)));
                    if (solid.test(only)) return new WalkGait.Hit(air, axis.mul(-Math.signum(step.dot(axis))));
                }
                return new WalkGait.Hit(air, new V3(0, 1, 0));
            }
            return null;
        };
    }

    private static double ramp(double x) {
        if (x < 8) return 0;
        if (x < 12) return 1;
        if (x < 16) return 2;
        if (x < 20) return 3;
        if (x < 36) return 4;
        if (x < 40) return 3;
        if (x < 44) return 2;
        if (x < 48) return 1;
        return 0;
    }

    private static V3[] homeFeet() {
        V3[] feet = new V3[4];
        V3 origin = new V3(0, -HOME[0].y(), 0);
        for (int i = 0; i < 4; i++) feet[i] = origin.add(HOME[i]);
        return feet;
    }

    private static WalkGait run(WalkCommand cmd, WalkGait.Ground ground, double seconds) {
        return run(cmd, ground, (o, r) -> true, seconds, true);
    }

    private static WalkGait run(WalkCommand cmd, WalkGait.Ground ground, WalkGait.Room room, double seconds, boolean expectMove) {
        WalkGait g = new WalkGait(KIN, HOME, GROUPS, new V3(0, -HOME[0].y(), 0), 0, homeFeet(), new double[4][3], 1, 2);
        steps(g, cmd, ground, room, seconds, expectMove);
        return g;
    }

    private static double steps(WalkGait g, WalkCommand cmd, WalkGait.Ground ground, double seconds, boolean expectMove) {
        return steps(g, cmd, ground, (o, r) -> true, seconds, expectMove);
    }

    private static double steps(WalkGait g, WalkCommand cmd, WalkGait.Ground ground, WalkGait.Room room, double seconds, boolean expectMove) {
        double top = g.origin().y();
        double[][] prevQ = new double[4][g.angles(0).length];
        for (int i = 0; i < 4; i++) prevQ[i] = g.angles(i).clone();
        int stalled = 0;
        boolean commanded = cmd.vx() != 0 || cmd.vz() != 0 || cmd.omega() != 0;
        for (int n = 0; n < seconds / DT; n++) {
            V3[] was = new V3[4];
            boolean[] air = new boolean[4];
            for (int i = 0; i < 4; i++) {
                was[i] = g.foot(i);
                air[i] = g.swinging(i);
            }
            V3 origin = g.origin();
            double heading = g.heading();
            g.step(cmd, DT, ground, room);
            top = Math.max(top, g.origin().y());
            if (expectMove && commanded) {
                boolean moved = Math.hypot(g.origin().x() - origin.x(), g.origin().z() - origin.z()) > 1e-9
                        || Math.abs(g.heading() - heading) > 1e-9;
                stalled = moved ? 0 : stalled + 1;
                assert stalled <= MAX_STALL : "gait stalled for " + stalled + " ticks at " + g.origin();
            }
            int up = 0;
            for (int i = 0; i < 4; i++) {
                if (g.swinging(i)) up++;
                else if (!air[i]) assert g.foot(i).equals(was[i]) : "a planted foot slid";
                V3 f = g.foot(i);
                WalkGait.Hit under = ground.cast(f.add(new V3(0, 3, 0)), f);
                assert under == null || under.at().y() - f.y() <= FLOOR_EPS : "leg " + i + " below floor at " + f;
                double[] q = g.angles(i);
                for (int j = 0; j < q.length; j++) {
                    assert Double.isFinite(q[j]) : "non-finite joint";
                    assert q[j] >= -2.4 - 1e-9 && q[j] <= 2.4 + 1e-9 : "joint " + j + " out of limits " + q[j];
                    double jump = Math.abs(LegKinematics.wrap(q[j] - prevQ[i][j]));
                    assert jump <= MAX_JOINT_STEP : "leg " + i + " joint " + j + " jumped " + jump;
                    prevQ[i][j] = q[j];
                }
                if (!g.swinging(i)) assert KIN[i].fk(q).tip().sub(WalkGait.turn(g.foot(i).sub(g.origin()), -g.heading())).len() < 0.05 : "leg " + i + " misses its foot";
            }
            assert up <= 2 : "too many legs in the air";
        }
        return top;
    }
}
