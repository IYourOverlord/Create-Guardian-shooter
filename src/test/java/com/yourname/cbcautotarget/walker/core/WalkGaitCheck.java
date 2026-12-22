package com.yourname.cbcautotarget.walker.core;

import com.yourname.cbcautotarget.walker.model.JointSpec;
import com.yourname.cbcautotarget.walker.model.LegSlot;
import com.yourname.cbcautotarget.walker.model.LegSpec;
import com.yourname.cbcautotarget.walker.model.Side;
import com.yourname.cbcautotarget.walker.model.WalkCommand;
import java.util.List;

public class WalkGaitCheck {
    private static final double DT = 0.025;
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
        WalkGait.Ground flat = (x, y, z) -> 0;

        WalkGait g = run(new WalkCommand(0, 0, 0), flat, 5);
        assert g.origin().x() == 0 && g.origin().z() == 0 : "moved without a command";

        g = run(new WalkCommand(1, 0, 0), flat, 20);
        assert g.origin().x() > 16 && Math.abs(g.origin().z()) < 1e-6 && g.stop().isEmpty() : "straight " + g.origin() + g.stop();

        g = run(new WalkCommand(1, 0, 0.5), flat, 20);
        assert Math.abs(g.heading()) > 1 && g.stop().isEmpty() : "arc " + g.heading() + g.stop();

        g = run(new WalkCommand(0, 0, 1), flat, 20);
        assert g.heading() > 3 && Math.hypot(g.origin().x(), g.origin().z()) < 1e-6 : "turn " + g.heading() + g.stop();

        g = run(new WalkCommand(1, 0, 0), (x, y, z) -> Math.max(0, Math.min(4, Math.floor((x - 6) / 4) + 1)), 40);
        assert g.origin().x() > 25 : "stairs " + g.origin() + g.stop();
        assert Math.abs(g.origin().y() - (4 - HOME[0].y())) < 0.1 : "height " + g.origin();

        g = run(new WalkCommand(1, 0, 0), (x, y, z) -> x > 10 ? y + 3 : 0, 30);
        assert g.origin().x() < 10 && !g.stop().isEmpty() : "wall " + g.origin() + " " + g.stop();

        V3 before = g.origin();
        steps(g, new WalkCommand(-1, 0, 0), (x, y, z) -> x > 10 ? y + 3 : 0, 6);
        assert g.origin().x() < before.x() - 3 && g.stop().isEmpty() : "back off " + g.origin() + g.stop();

        steps(g, WalkCommand.ZERO, flat, 6);
        for (int i = 0; i < 4; i++) {
            V3 nominal = g.origin().add(WalkGait.turn(HOME[i], g.heading()));
            assert !g.swinging(i) && Math.hypot(g.foot(i).x() - nominal.x(), g.foot(i).z() - nominal.z()) < 0.2 : "settle " + i;
        }
        System.out.println("WalkGaitCheck ok");
    }

    private static WalkGait run(WalkCommand cmd, WalkGait.Ground ground, double seconds) {
        V3 origin = new V3(0, -HOME[0].y(), 0);
        V3[] feet = new V3[4];
        double[][] q = new double[4][3];
        for (int i = 0; i < 4; i++) feet[i] = origin.add(HOME[i]);
        WalkGait g = new WalkGait(KIN, HOME, GROUPS, origin, 0, feet, q, 1, 2);
        steps(g, cmd, ground, seconds);
        return g;
    }

    private static void steps(WalkGait g, WalkCommand cmd, WalkGait.Ground ground, double seconds) {
        for (int n = 0; n < seconds / DT; n++) {
            V3[] was = new V3[4];
            boolean[] air = new boolean[4];
            for (int i = 0; i < 4; i++) {
                was[i] = g.foot(i);
                air[i] = g.swinging(i);
            }
            g.step(cmd, DT, ground, (o, h) -> true);
            int up = 0;
            for (int i = 0; i < 4; i++) {
                if (g.swinging(i)) up++;
                else if (!air[i]) assert g.foot(i).equals(was[i]) : "a planted foot slid";
                if (!g.swinging(i)) assert KIN[i].fk(g.angles(i)).tip().sub(WalkGait.turn(g.foot(i).sub(g.origin()), -g.heading())).len() < 0.05 : "leg " + i + " misses its foot";
            }
            assert up <= 2 : "too many legs in the air";
        }
    }
}
