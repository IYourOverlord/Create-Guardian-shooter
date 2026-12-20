package com.yourname.cbcautotarget.walker.core;

import com.yourname.cbcautotarget.walker.model.JointSpec;
import com.yourname.cbcautotarget.walker.model.LegSlot;
import com.yourname.cbcautotarget.walker.model.LegSpec;
import com.yourname.cbcautotarget.walker.model.PresetDef;
import com.yourname.cbcautotarget.walker.model.Rig;
import com.yourname.cbcautotarget.walker.model.Side;
import com.yourname.cbcautotarget.walker.model.WalkCommand;
import java.util.List;

public final class FreeGaitSwingCheck {
    private static LegSpec leg(Side side, int index, double[][] j, V3 hip, V3 tip) {
        JointSpec[] js = new JointSpec[3];
        for (int k = 0; k < 3; k++)
            js[k] = new JointSpec(k + 1, new V3(j[k][0], j[k][1], j[k][2]), new V3(j[k][3], j[k][4], j[k][5]), j[k][6], -Math.PI, Math.PI, 0);
        return new LegSpec(new LegSlot(side, index), hip, List.of(js), tip, List.of(1.0, 3.0, 2.5));
    }

    private static FreeGait engine() {
        Rig rig = new Rig(List.of(
                leg(Side.LEFT, 1, new double[][]{{0, -1, 0, 1, -2, -1, -1.11}, {0.9, 0, 0.44, 1, -3, -1, 1.55}, {0.9, 0, 0.45, 2.34, -3.05, -3.69, -1.21}}, new V3(1, -2, -1), new V3(2.71, -5.41, -4.43)),
                leg(Side.LEFT, 2, new double[][]{{0, -1, 0, -1, -2, -1, 1.49}, {-1, 0, 0.08, -1, -3, -0.98, -1.61}, {-1, 0, 0.08, -1.23, -2.93, -3.97, 1.6}}, new V3(-1, -2, -1), new V3(-1.23, -5.43, -3.96)),
                leg(Side.RIGHT, 1, new double[][]{{0, -1, 0, 1, -2, 1, 0.92}, {-0.79, 0, 0.61, 1, -3, 1, 1.57}, {-0.8, 0, 0.61, 2.81, -3, 3.39, -1.52}}, new V3(1, -2, 1), new V3(2.88, -5.5, 3.48)),
                leg(Side.RIGHT, 2, new double[][]{{0, -1, 0, -1, -2, 1, -1.29}, {0.96, 0, 0.28, -1, -3, 1, -1.59}, {0.96, 0, 0.28, -1.82, -2.96, 3.87, 1.55}}, new V3(-1, -2, 1), new V3(-1.84, -5.46, 3.96))),
                new V3(3, 3, 3));
        FreeGait g = FreeGait.of(rig, new PresetDef(1, "quad_crawl", 4, List.of(), 0.78, 0.95, 1, 0.5, 1.6, 2.5, 1.25, 0.4, true, true, 1), 1);
        g.balance(2.5, 0.1, 1.5, 0.5);
        g.sense(null, new V3(0, 1, 0), new boolean[]{true, true, true, true});
        return g;
    }

    private static double[] swings() {
        double dt = 0.02, lo = 9, hi = 0, time = 0;
        FreeGait g = engine();
        WalkCommand go = new WalkCommand(1, 0, 0);
        double[] start = new double[4];
        boolean[] was = new boolean[4];
        for (int t = 0; t < 1500; t++) {
            GaitEngine.Out[] o = g.step(go, dt);
            time += dt;
            for (int i = 0; i < 4; i++) {
                if (o[i].swing() && !was[i]) start[i] = time;
                if (!o[i].swing() && was[i]) {
                    lo = Math.min(lo, time - start[i]);
                    hi = Math.max(hi, time - start[i]);
                }
                was[i] = o[i].swing();
            }
        }
        return new double[]{lo, hi};
    }

    public static void main(String[] a) {
        V3 z = new V3(0, 0, 0);
        assert new JointSpec(1, z, z, 0, -Math.PI, Math.PI, 0).maxAngle() == JointSpec.STOP : "joint stop not applied";
        assert new JointSpec(1, z, z, 3, -Math.PI, Math.PI, 0).maxAngle() == 3 : "scanned angle outside the joint range";
        double dt = 0.02;
        FreeGait g = engine();
        WalkCommand go = new WalkCommand(1, 0, 0);
        int leg = -1;
        GaitEngine.Out[] out = null;
        for (int t = 0; t < 3000 && leg < 0; t++) {
            out = g.step(go, dt);
            for (int i = 0; i < out.length && leg < 0; i++) if (out[i].swing()) leg = i;
        }
        assert leg >= 0 : "no leg ever stepped";
        V3 from = out[leg].tip().add(g.shift());
        double time = 0, top = 0, ground = g.stand(leg).y(), sec = 0, drift = 0, riseTop = 0, lastPhase = 0;
        V3 u = g.stride(leg);
        double vx = u.x() / g.stanceSec, vz = u.z() / g.stanceSec;
        boolean landed = false;
        for (int t = 0; t < 3000 && !landed; t++) {
            V3 tip = out[leg].tip();
            double lift = tip.y() - ground, phase = out[leg].phase();
            top = Math.max(top, lift);
            if (phase <= 0.3) {
                riseTop = Math.max(riseTop, lift);
                V3 at = tip.add(g.shift());
                drift = Math.max(drift, Math.hypot(at.x() - (from.x() + vx * time), at.z() - (from.z() + vz * time)));
            }
            lastPhase = phase;
            time += dt;
            out = g.step(go, dt);
            landed = !out[leg].swing();
        }
        assert landed : "swing never finished";
        assert top > 1.0 : "foot not lifted high, top " + top;
        assert riseTop >= 0.97 * top : "foot not at full height when the rise stage ends: " + riseTop + " of " + top;
        assert drift < 0.05 : "foot moved sideways during the rise stage: " + drift;
        assert time > 0.9 : "swing below the floor: " + time;
        double[] sw = swings();
        assert sw[0] < 1.2 : "short step not sped up: " + sw[0];
        assert sw[1] > 1.5 : "full step too fast for the motors: " + sw[1];

        FreeGait slow = engine();
        slow.track(new double[]{3, 3, 3, 3});
        int swinger = -1;
        for (int t = 0; t < 3000 && swinger < 0; t++) {
            GaitEngine.Out[] o = slow.step(go, dt);
            for (int i = 0; i < o.length && swinger < 0; i++) if (o[i].swing()) swinger = i;
        }
        double p0 = 0, p1 = 0;
        for (int t = 0; t < 50; t++) {
            GaitEngine.Out[] o = slow.step(go, dt);
            if (t == 0) p0 = o[swinger].phase();
            p1 = o[swinger].phase();
        }
        assert p1 - p0 < 0.12 * (50 * dt / slow.swingLeft(swinger, 0)) + 0.02 : "foot did not wait for lagging joints: " + (p1 - p0);
    }
}
