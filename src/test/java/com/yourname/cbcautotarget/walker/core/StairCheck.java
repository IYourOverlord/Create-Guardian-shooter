package com.yourname.cbcautotarget.walker.core;

import com.yourname.cbcautotarget.walker.model.JointSpec;
import com.yourname.cbcautotarget.walker.model.LegSlot;
import com.yourname.cbcautotarget.walker.model.LegSpec;
import com.yourname.cbcautotarget.walker.model.Side;
import java.util.ArrayList;
import java.util.List;

public final class StairCheck {
    private static double slope(double rise) {
        StancePlanner p = new StancePlanner(4, 2);
        double[] x = {3, 3, -3, -3}, z = {-3, 3, -3, 3}, ground = {rise, rise, 0, 0};
        p.follow(x, z, 0.4);
        for (int t = 0; t < 200; t++) p.step(false, new boolean[4], ground, 0.05);
        return p.slopeX();
    }

    public static void main(String[] a) {
        assert Math.abs(slope(1)) < 1e-6 : "hull tilted for a single block: " + slope(1);
        assert slope(2) > 0.1 : "hull stayed level on a two-block rise: " + slope(2);

        double[] h = new double[FootPlan.CELLS];
        for (int c = 0; c < h.length; c++) h[c] = c % FootPlan.N >= 3 ? 1 : 0;
        FootPlan.Pick pick = FootPlan.choose(h, 1, 0, 2, 1, 0, c -> c == 12 ? 0 : Double.NaN);
        assert pick.height() - h[pick.index()] <= FootPlan.FLAT + 1e-9 : "foot raised onto the neighbouring step: " + pick.height();

        StancePlanner t = new StancePlanner(4, 2);
        t.follow(new double[]{3, 3, -3, -3}, new double[]{-3, 3, -3, 3}, 0.4);
        for (int i = 0; i < 20; i++) t.twist(new double[]{0, 0, 0, 2.18}, new boolean[]{true, true, true, false}, new boolean[4], 1, 0.05);
        assert t.twist(3) > 0 : "hanging foot ignored beyond the gap limit";
        for (int i = 0; i < 200; i++) t.twist(new double[]{0, 0, 0, 2.18}, new boolean[]{true, true, true, false}, new boolean[4], 1, 0.05);
        assert t.twist(3) > 1.2 : "hanging foot stops short of the ground: " + t.twist(3);
        StancePlanner w = new StancePlanner(4, 2);
        w.follow(new double[]{3, 3, -3, -3}, new double[]{-3, 3, -3, 3}, 0.4);
        for (int i = 0; i < 20; i++) w.twist(new double[]{0, 0, 0, 2.18}, new boolean[]{true, true, true, false}, new boolean[]{false, false, false, true}, 1, 0.05);
        assert w.twist(3) == 0 : "twist wound up on a leg that cannot follow";

        double[][] axes = {{0, -1, 0}, {0.88, 0, 0.47}, {0.88, 0, 0.47}}, points = {{1, -3, -1}, {1, -4, -1}, {2.19, -2.4, -3.25}};
        double[] zero = {-1.08, 2.13, -2.25};
        List<JointSpec> joints = new ArrayList<>();
        for (int i = 0; i < 3; i++)
            joints.add(new JointSpec(i + 1, new V3(axes[i][0], axes[i][1], axes[i][2]).unit(), new V3(points[i][0], points[i][1], points[i][2]), zero[i], -Math.PI, Math.PI, 0));
        V3 up = new V3(0, 1, 0), tip = new V3(2.05, -4.89, -2.99);
        LegKinematics kin = new LegKinematics(new LegSpec(new LegSlot(Side.LEFT, 1), new V3(1, -3, -1), joints, tip, List.of(1.0, 3.0, 2.5), up));
        double best = 0;
        for (double off = 0; off <= 4; off += 0.1) {
            LegKinematics.Fit fit = kin.fit(tip, 0, off, up, up, zero.clone());
            assert fit != null : "no fit at off " + off;
            double[] q = fit.solution().angles();
            double lift = kin.fk(q).tip().y() - tip.y();
            assert kin.fk(q).tip().sub(tip.add(up.mul(lift))).len() < 1e-4 : "inaccurate solve at off " + off;
            assert lift >= Math.min(off, best) - 0.25 * off - 1e-4 : "foot dropped to " + lift + " at off " + off + " after " + best;
            best = Math.max(best, lift);
        }
        for (double side = -2; side <= 0; side += 0.5) {
            LegKinematics.Fit fit = kin.fit(tip.add(new V3(0, 0, side)), 0, 0, up, up, zero.clone());
            assert fit != null : "no fit for a sideways foot at " + side;
            assert kin.fk(fit.solution().angles()).tip().sub(tip.add(new V3(0, 0, side))).len() < 1e-4 : "inaccurate sideways solve at " + side;
        }
    }
}
