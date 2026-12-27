package com.yourname.cbcautotarget.walker.core;

import com.yourname.cbcautotarget.walker.model.WalkCommand;
import java.util.function.Predicate;
import org.joml.Quaterniond;

public class PostureCheck {
    private static final double DT = 0.025;

    public static void main(String[] args) {
        WalkGaitCheck.rig();
        WalkGait.Ground ground = WalkGaitCheck.march(p -> p.y() < 0);

        WalkGait g = WalkGaitCheck.fresh(1);
        double top = 0;
        for (int n = 0; n < 10 / DT; n++) {
            g.step(new WalkCommand(1, 0, 0), DT, ground, (at, rot) -> true);
            top = Math.max(top, g.body().y() - g.origin().y());
        }
        assert top > 0.05 && top < 0.1 : "sway " + top;
        for (int n = 0; n < 5 / DT; n++) g.step(WalkCommand.ZERO, DT, ground, (at, rot) -> true);
        assert g.body().sub(g.origin()).len() < 1e-9 : "sway at rest";
        g.flinch();
        double low = 0;
        for (int n = 0; n < 1 / DT; n++) {
            g.step(WalkCommand.ZERO, DT, ground, (at, rot) -> true);
            low = Math.min(low, g.body().y() - g.origin().y());
        }
        assert low < -0.15 && g.body().sub(g.origin()).len() < 1e-9 : "flinch " + low;

        for (double width : new double[]{8, 7, 6, 5.5}) {
            WalkGait through = corridor(width / 2);
            assert through.origin().x() > 20 && !through.tucked() && through.stop().isEmpty() : "corridor " + width + through.origin() + through.tucked() + through.stop();
        }
        System.out.println("PostureCheck ok");
    }

    private static WalkGait corridor(double half) {
        Predicate<V3> walls = p -> p.x() > 6 && p.x() < 14 && Math.abs(p.z()) > half;
        WalkGait g = WalkGaitCheck.fresh(1);
        WalkGait.Ground ground = WalkGaitCheck.march(p -> p.y() < 0);
        for (int n = 0; n < 60 / DT; n++) {
            g.step(new WalkCommand(1, 0, 0), DT, ground, new WalkGait.Room() {
                @Override
                public boolean free(V3 at, Quaterniond frame) {
                    for (int i = 0; i < 4; i++) if (hits(i, g.angles(i), at, frame, walls)) return false;
                    return true;
                }

                @Override
                public boolean leg(int i, double[] angles, V3 at, Quaterniond frame, WalkGait.Hit spot) {
                    return !hits(i, angles, at, frame, walls);
                }
            });
        }
        return g;
    }

    private static boolean hits(int leg, double[] q, V3 at, Quaterniond frame, Predicate<V3> solid) {
        LegKinematics.Pose pose = WalkGaitCheck.KIN[leg].fk(q);
        for (int j = 0; j < 3; j++) {
            V3 a = pose.points()[j], b = j < 2 ? pose.points()[j + 1] : pose.tip();
            for (int k = 0; k <= 8; k++)
                if (solid.test(at.add(WalkGait.rotate(frame, a.add(b.sub(a).mul(k / 8.0)))))) return true;
        }
        return false;
    }
}
