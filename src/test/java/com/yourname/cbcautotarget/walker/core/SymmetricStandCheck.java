package com.yourname.cbcautotarget.walker.core;

import com.yourname.cbcautotarget.walker.model.JointSpec;
import com.yourname.cbcautotarget.walker.model.LegSlot;
import com.yourname.cbcautotarget.walker.model.LegSpec;
import com.yourname.cbcautotarget.walker.model.PresetDef;
import com.yourname.cbcautotarget.walker.model.Rig;
import com.yourname.cbcautotarget.walker.model.Side;
import com.yourname.cbcautotarget.walker.model.WalkCommand;
import java.util.ArrayList;
import java.util.List;

public final class SymmetricStandCheck {
    private static LegSpec leg(Side side, int index, double x, double z, double zero1, double ax, double az, V3 knee, V3 tip, double zero2, double zero3) {
        V3 hip = new V3(x, -3, z), axis = new V3(ax, 0, az).unit();
        double[] zero = {zero1, zero2, zero3};
        V3[] axes = {new V3(0, -1, 0), axis, axis}, points = {hip, new V3(x, -4, z), knee};
        List<JointSpec> joints = new ArrayList<>();
        for (int i = 0; i < 3; i++) joints.add(new JointSpec(i + 1, axes[i], points[i], zero[i], -2.4, 2.4, 0));
        return new LegSpec(new LegSlot(side, index), hip, joints, tip, List.of(1.0, 3.0, 2.5), new V3(0, 1, 0));
    }

    public static void main(String[] a) {
        Rig rig = new Rig(List.of(
                leg(Side.LEFT, 1, 1, -1, -0.488, 0.469, 0.883, new V3(3.606, -3.431, -2.376), new V3(3.722, -5.927, -2.432), 1.762, -1.710),
                leg(Side.LEFT, 2, -1, -1, 0.377, -0.368, 0.930, new V3(-3.786, -3.712, -2.099), new V3(-3.905, -6.208, -2.140), -1.667, 1.617),
                leg(Side.RIGHT, 1, 1, 1, 0.803, -0.720, 0.694, new V3(3.055, -3.472, 3.129), new V3(3.126, -5.970, 3.206), 1.742, -1.705),
                leg(Side.RIGHT, 2, -1, 1, -0.345, 0.338, 0.941, new V3(-3.683, -3.076, 1.964), new V3(-3.796, -5.573, 2.004), -1.884, 1.836)),
                new V3(3, 3, 3));
        V3 com = new V3(0, -3, 0);
        Rig even = StandPose.symmetric(rig, com);
        assert even != rig : "no symmetric stand found";
        V3 first = even.legs().get(0).tip();
        for (LegSpec l : even.legs()) {
            V3 t = l.tip();
            assert Math.abs(Math.abs(t.x() - com.x()) - Math.abs(first.x() - com.x())) < 0.01 : "uneven x " + t;
            assert Math.abs(Math.abs(t.z() - com.z()) - Math.abs(first.z() - com.z())) < 0.01 : "uneven z " + t;
            assert Math.abs(t.y() - first.y()) < 0.01 : "uneven y " + t;
        }
        FreeGait g = FreeGait.of(even, new PresetDef(1, "quad_crawl", 4, List.of(), 0.78, 0.95, 1, 0.5, 1.6, 2.5, 1.25, 0.4, true, true, 1), 1);
        g.balance(2.5, 0.46, 1.5, 0.5);
        for (int i = 0; i < 4; i++) g.start(i, rig.legs().get(i).tip());
        GaitEngine.Out[] out = null;
        for (int tick = 0; tick < 600; tick++) {
            g.sense(com, new V3(0, 1, 0), new boolean[]{true, true, true, true});
            out = g.step(WalkCommand.ZERO, 0.05);
        }
        for (int i = 0; i < 4; i++) {
            V3 d = out[i].tip().add(g.shift()).sub(g.stand(i));
            assert !out[i].swing() && Math.hypot(d.x(), d.z()) < 0.06 : "leg " + i + " did not step into the stand: " + d;
        }
    }
}
