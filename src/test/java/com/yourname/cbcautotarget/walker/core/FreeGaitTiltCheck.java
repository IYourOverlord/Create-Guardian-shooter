package com.yourname.cbcautotarget.walker.core;

import com.yourname.cbcautotarget.walker.model.JointSpec;
import com.yourname.cbcautotarget.walker.model.LegSlot;
import com.yourname.cbcautotarget.walker.model.LegSpec;
import com.yourname.cbcautotarget.walker.model.PresetDef;
import com.yourname.cbcautotarget.walker.model.Rig;
import com.yourname.cbcautotarget.walker.model.Side;
import com.yourname.cbcautotarget.walker.model.WalkCommand;
import java.util.List;

public final class FreeGaitTiltCheck {
    private static LegSpec leg(Side side, int index, double[][] j, V3 hip, V3 tip) {
        JointSpec[] js = new JointSpec[3];
        for (int k = 0; k < 3; k++)
            js[k] = new JointSpec(k + 1, new V3(j[k][0], j[k][1], j[k][2]), new V3(j[k][3], j[k][4], j[k][5]), j[k][6], -Math.PI, Math.PI, 0);
        return new LegSpec(new LegSlot(side, index), hip, List.of(js), tip, List.of(1.0, 3.0, 2.5));
    }

    private static double firstLift(double tiltDeg, double aligned, boolean[] grounded) {
        Rig rig = new Rig(List.of(
                leg(Side.LEFT, 1, new double[][]{{0, -1, 0, 1, -2, -1, -1.11}, {0.9, 0, 0.44, 1, -3, -1, 1.55}, {0.9, 0, 0.45, 2.34, -3.05, -3.69, -1.21}}, new V3(1, -2, -1), new V3(2.71, -5.41, -4.43)),
                leg(Side.LEFT, 2, new double[][]{{0, -1, 0, -1, -2, -1, 1.49}, {-1, 0, 0.08, -1, -3, -0.98, -1.61}, {-1, 0, 0.08, -1.23, -2.93, -3.97, 1.6}}, new V3(-1, -2, -1), new V3(-1.23, -5.43, -3.96)),
                leg(Side.RIGHT, 1, new double[][]{{0, -1, 0, 1, -2, 1, 0.92}, {-0.79, 0, 0.61, 1, -3, 1, 1.57}, {-0.8, 0, 0.61, 2.81, -3, 3.39, -1.52}}, new V3(1, -2, 1), new V3(2.88, -5.5, 3.48)),
                leg(Side.RIGHT, 2, new double[][]{{0, -1, 0, -1, -2, 1, -1.29}, {0.96, 0, 0.28, -1, -3, 1, -1.59}, {0.96, 0, 0.28, -1.82, -2.96, 3.87, 1.55}}, new V3(-1, -2, 1), new V3(-1.84, -5.46, 3.96))),
                new V3(3, 3, 3));
        FreeGait g = FreeGait.of(rig, new PresetDef(1, "quad_crawl", 4, List.of(), 0.78, 0.95, 1, 0.5, 1.6, 2.5, 1.25, 0.4, true, true, 1), 1);
        g.balance(0.3, 0.1, 1.5, 0.5);
        double r = Math.toRadians(tiltDeg), dt = 0.05;
        for (int t = 0; t < 400; t++) {
            g.sense(new V3(-0.5, -1, 2), new V3(Math.sin(r), Math.cos(r), 0), grounded);
            g.align(aligned);
            for (GaitEngine.Out o : g.step(new WalkCommand(1, 0, 0), dt)) if (o.swing()) return t * dt;
        }
        return -1;
    }

    public static void main(String[] a) {
        boolean[] three = {true, true, true, false};
        double flat = firstLift(0, Double.POSITIVE_INFINITY, three);
        assert flat >= 0 : "flat body never lifted";
        double steep = firstLift(35, Double.POSITIVE_INFINITY, three);
        assert steep >= 0 && steep < 6 : "tilted body deadlocked, no leg lifted";
        assert firstLift(35, 10, three) <= flat + 1e-9 : "body aligned with the slope still waited";
        double[] h = new double[FootPlan.CELLS];
        for (int c = 0; c < h.length; c++) h[c] = 0;
        assert FootPlan.choose(h, 1, 0, 1, 1, 0, c -> 0).found() : "flat grid has no foothold";
        assert !FootPlan.choose(h, 1, 0, 1, 1, 0, c -> Double.NaN).found() : "rejected grid reported a foothold";
    }
}
