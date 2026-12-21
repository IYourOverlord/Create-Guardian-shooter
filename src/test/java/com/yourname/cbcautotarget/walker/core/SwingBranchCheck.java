package com.yourname.cbcautotarget.walker.core;

import com.yourname.cbcautotarget.walker.model.JointSpec;
import com.yourname.cbcautotarget.walker.model.LegSlot;
import com.yourname.cbcautotarget.walker.model.LegSpec;
import com.yourname.cbcautotarget.walker.model.Side;
import java.util.ArrayList;
import java.util.List;

public final class SwingBranchCheck {
    public static void main(String[] a) {
        double[][] axes = {{0, -1, 0}, {0.88, 0, 0.47}, {0.88, 0, 0.47}}, points = {{1, -3, -1}, {1, -4, -1}, {2.19, -2.4, -3.25}};
        double[] zero = {-1.08, 2.13, -2.25};
        List<JointSpec> joints = new ArrayList<>();
        for (int i = 0; i < 3; i++)
            joints.add(new JointSpec(i + 1, new V3(axes[i][0], axes[i][1], axes[i][2]).unit(), new V3(points[i][0], points[i][1], points[i][2]), zero[i], -Math.PI, Math.PI, 0));
        V3 up = new V3(0, 1, 0), tip = new V3(2.05, -4.89, -2.99);
        LegSpec leg = new LegSpec(new LegSlot(Side.LEFT, 1), new V3(1, -3, -1), joints, tip, List.of(1.0, 3.0, 2.5), up);
        LegKinematics kin = new LegKinematics(leg);
        for (double hump = 0.4; hump <= 1.3; hump += 0.1) {
            LegKinematics.Fit fit = kin.fit(tip.add(new V3(-0.38, hump, 0)), hump, 0, up, up, zero.clone());
            assert fit != null : "no fit at hump " + hump;
            double[] q = fit.solution().angles();
            LegKinematics.Pose pose = kin.fk(q);
            assert Math.abs(LegKinematics.wrap(q[0] - zero[0])) < 1 : "hip yaw flipped to the mirrored branch at hump " + hump;
            assert pose.sole().y() > 0.9 && pose.points()[2].y() > pose.tip().y() : "leg turned inside out at hump " + hump;
        }
    }
}
