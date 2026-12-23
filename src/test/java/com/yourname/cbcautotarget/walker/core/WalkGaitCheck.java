package com.yourname.cbcautotarget.walker.core;

import com.yourname.cbcautotarget.walker.model.JointSpec;
import com.yourname.cbcautotarget.walker.model.LegSlot;
import com.yourname.cbcautotarget.walker.model.LegSpec;
import com.yourname.cbcautotarget.walker.model.Side;
import com.yourname.cbcautotarget.walker.model.WalkCommand;
import java.util.List;

public class WalkGaitCheck {
    private static final double DT = 0.025;
    private static final double FLOOR_EPS = 0.02;
    private static final double MAX_JOINT_STEP = 0.6;
    private static final int MAX_STALL = 4;
    private static final int[][] CORNERS = {{1, -1}, {1, 1}, {-1, -1}, {-1, 1}};
    private static final int[] GROUPS = {0, 1, 1, 0};
    private static final LegKinematics[] KIN = new LegKinematics[4];
    private static final V3[] HOME = new V3[4];

    public static void main(String[] args) {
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
        LegKinematics.Pose far = KIN[0].fk(new double[]{-2, 0, 0});
        LegKinematics.Solution across = KIN[0].solve(far.tip(), far.sole(), new double[]{2, 0, 0});
        assert KIN[0].fk(across.angles()).tip().sub(far.tip()).len() < 0.05 : "joint stuck at stop";

        WalkGait.Ground flat = (x, y, z) -> 0;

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

        g = run(new WalkCommand(1, 0, 0), (x, y, z) -> Math.max(0, Math.min(4, Math.floor((x - 6) / 4) + 1)), 40);
        assert g.origin().x() > 25 : "stairs " + g.origin() + g.stop();
        assert Math.abs(g.origin().y() - (4 - HOME[0].y())) < 0.1 : "height " + g.origin();

        g = new WalkGait(KIN, HOME, GROUPS, new V3(0, -HOME[0].y(), 0), 0, homeFeet(), new double[4][3], 1, 2);
        double baseY = g.origin().y();
        double top = steps(g, new WalkCommand(1, 1, 0), (x, y, z) -> ramp(x), 78, true);
        assert top - baseY > 3.5 : "angled stairs up " + top + " base " + baseY;
        assert Math.abs(g.origin().y() - baseY) < 0.5 && g.stop().isEmpty() : "angled stairs down " + g.origin() + g.stop();

        g = run(new WalkCommand(1, 0, 0), (x, y, z) -> x > 10 ? -6 : 0, (o, h) -> true, 30, false);
        assert g.origin().x() < 9 && !g.stop().isEmpty() : "drop " + g.origin() + " " + g.stop();

        WalkGait.Room fence = new WalkGait.Room() {
            @Override
            public boolean free(V3 origin, double heading) {
                return true;
            }

            @Override
            public boolean leg(int i, double[] angles, V3 origin, double heading) {
                return origin.add(WalkGait.turn(KIN[i].fk(angles).tip(), heading)).x() <= 10;
            }
        };
        g = run(new WalkCommand(1, 0, 0), (x, y, z) -> 0, fence, 30, false);
        for (int i = 0; i < 4; i++) assert g.foot(i).x() <= 10.05 : "foot stepped past the fence " + g.foot(i);
        assert g.origin().x() > 2 && !g.stop().isEmpty() : "fence " + g.origin() + " " + g.stop();

        WalkGait.Ground wall = (x, y, z) -> x > 10 ? y + 3 : 0;
        g = run(new WalkCommand(1, 0, 0), wall, (o, h) -> true, 30, false);
        assert g.origin().x() < 9 && !g.stop().isEmpty() : "wall " + g.origin() + " " + g.stop();

        V3 before = g.origin();
        steps(g, new WalkCommand(-1, 0, 0), wall, 6, false);
        assert g.origin().x() < before.x() - 3 && g.stop().isEmpty() : "back off " + g.origin() + g.stop();

        steps(g, WalkCommand.ZERO, flat, 6, true);
        for (int i = 0; i < 4; i++) {
            V3 nominal = g.origin().add(WalkGait.turn(HOME[i], g.heading()));
            assert !g.swinging(i) && Math.hypot(g.foot(i).x() - nominal.x(), g.foot(i).z() - nominal.z()) < 0.2 : "settle " + i;
        }
        System.out.println("WalkGaitCheck ok");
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
        return run(cmd, ground, (o, h) -> true, seconds, true);
    }

    private static WalkGait run(WalkCommand cmd, WalkGait.Ground ground, WalkGait.Room room, double seconds, boolean expectMove) {
        WalkGait g = new WalkGait(KIN, HOME, GROUPS, new V3(0, -HOME[0].y(), 0), 0, homeFeet(), new double[4][3], 1, 2);
        steps(g, cmd, ground, room, seconds, expectMove);
        return g;
    }

    private static double steps(WalkGait g, WalkCommand cmd, WalkGait.Ground ground, double seconds, boolean expectMove) {
        return steps(g, cmd, ground, (o, h) -> true, seconds, expectMove);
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
                assert ground.at(f.x(), f.y(), f.z()) - f.y() <= FLOOR_EPS : "leg " + i + " below floor at " + f;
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
