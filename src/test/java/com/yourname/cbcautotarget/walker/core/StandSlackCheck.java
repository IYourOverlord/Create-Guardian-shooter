package com.yourname.cbcautotarget.walker.core;

import com.yourname.cbcautotarget.walker.model.JointSpec;
import com.yourname.cbcautotarget.walker.model.LegSlot;
import com.yourname.cbcautotarget.walker.model.LegSpec;
import com.yourname.cbcautotarget.walker.model.Rig;
import com.yourname.cbcautotarget.walker.model.Side;
import java.util.ArrayList;
import java.util.List;

public final class StandSlackCheck {
    public static void main(String[] a) {
        double[][] axes = {{0, -1, 0}, {0.88, 0, 0.47}, {0.88, 0, 0.47}}, points = {{1, -3, -1}, {1, -4, -1}, {2.19, -2.4, -3.25}};
        double[] zero = {-1.08, 2.13, -2.25};
        List<JointSpec> joints = new ArrayList<>();
        for (int i = 0; i < 3; i++)
            joints.add(new JointSpec(i + 1, new V3(axes[i][0], axes[i][1], axes[i][2]).unit(), new V3(points[i][0], points[i][1], points[i][2]), zero[i], -Math.PI, Math.PI, 0));
        LegSpec leg = new LegSpec(new LegSlot(Side.LEFT, 1), new V3(1, -3, -1), joints, new V3(2.05, -4.89, -2.99), List.of(1.0, 3.0, 2.5), new V3(0, 1, 0));
        Rig rig = new Rig(List.of(leg), new V3(3, 3, 3));
        assert StandPose.cramped(rig) : "fixture must sit against the joint stops";
        Rig out = StandPose.align(rig).rig();
        assert !StandPose.cramped(out) : "stance still sits against the joint stops";
        assert !StandPose.tilted(out) : "sole not level";
        LegKinematics kin = new LegKinematics(out.legs().get(0));
        LegKinematics.Fit fit = kin.fit(out.legs().get(0).tip().add(new V3(-0.3, 1, 0)), 1, 0, new V3(0, 1, 0), new V3(0, 1, 0), LegKinematics.zero(out.legs().get(0)));
        assert fit != null && fit.step() == 0 : "full swing hump not reachable";
    }
}
