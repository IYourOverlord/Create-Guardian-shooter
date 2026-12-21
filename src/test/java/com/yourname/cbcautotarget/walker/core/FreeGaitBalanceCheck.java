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

public final class FreeGaitBalanceCheck {
    private static LegSpec leg(Side side, int index, double x, double z) {
        V3 hip = new V3(x, -3, z), axis = new V3(z, 0, -x).unit();
        V3 knee = new V3(x * 3, -3.5, z * 3), tip = new V3(x * 3.2, -6, z * 3.2);
        V3[] axes = {new V3(0, -1, 0), axis, axis}, points = {hip, new V3(x, -4, z), knee};
        List<JointSpec> joints = new ArrayList<>();
        for (int i = 0; i < 3; i++) joints.add(new JointSpec(i + 1, axes[i], points[i], 0, -2.4, 2.4, 0));
        return new LegSpec(new LegSlot(side, index), hip, joints, tip, List.of(1.0, 3.0, 2.5), new V3(0, 1, 0));
    }

    private static boolean stepped(Rig rig, double shiftX) {
        FreeGait g = FreeGait.of(rig, new PresetDef(1, "quad_crawl", 4, List.of(), 0.78, 0.95, 1, 0.5, 1.6, 2.5, 1.25, 0.4, true, true, 1), 1);
        g.balance(2.5, 0.25, 1.5, 0.5);
        for (int tick = 0; tick < 200; tick++) {
            for (int i = 0; i < 4; i++) g.measure(i, rig.legs().get(i).tip().add(new V3(shiftX, 0, 0)));
            g.sense(new V3(0, -3, 0), new V3(0, 1, 0), new boolean[]{true, true, true, true});
            for (GaitEngine.Out o : g.step(new WalkCommand(1, 0, 0), 0.05))
                if (o.swing()) return true;
        }
        return false;
    }

    public static void main(String[] a) {
        Rig rig = new Rig(List.of(leg(Side.LEFT, 1, 1, -1), leg(Side.LEFT, 2, -1, -1), leg(Side.RIGHT, 1, 1, 1), leg(Side.RIGHT, 2, -1, 1)), new V3(3, 3, 3));
        assert stepped(rig, 0) : "balanced walker never lifted a leg";
        assert !stepped(rig, 6) : "leg lifted while the real feet do not surround the centre of mass";
    }
}
