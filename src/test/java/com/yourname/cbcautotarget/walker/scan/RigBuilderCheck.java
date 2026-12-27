package com.yourname.cbcautotarget.walker.scan;

import com.yourname.cbcautotarget.walker.core.V3;
import com.yourname.cbcautotarget.walker.scan.RigBuilder.BodyRec;
import com.yourname.cbcautotarget.walker.scan.RigBuilder.JointRec;
import com.yourname.cbcautotarget.walker.scan.ScanReport.LegStatus;
import java.util.List;

public final class RigBuilderCheck {
    private static JointRec motor(String owner, String companion, double z) {
        return new JointRec(owner + ">" + companion, companion, owner, companion, true, new V3(0, 0, z), new V3(0, 1, 0), 0);
    }

    private static BodyRec foot(String id, double z) {
        return new BodyRec(id, List.of(new V3(0, -3, z)), List.of(new V3(0, 1, 0)));
    }

    public static void main(String[] args) {
        var joints = List.of(
                motor("hull", "l1", -1), motor("l1", "l2", -2),
                motor("hull", "r1", 1), motor("r1", "r2", 2),
                motor("hull", "gun", 0),
                motor("hull", "yaw", 1), motor("yaw", "pitch", 1));
        var report = RigBuilder.build(new RigBuilder.Input("hull", new V3(3, 1, 3), joints, List.of(foot("l2", -3), foot("r2", 3)))).report();
        assert report.legs().size() == 2 && report.count(LegStatus.OK) == 2 : report.text();
        assert report.warnings().size() == 2 : report.text();

        var stub = RigBuilder.build(new RigBuilder.Input("hull", new V3(3, 1, 3), List.of(motor("hull", "s", 1)), List.of(foot("s", 1)))).report();
        assert stub.count(LegStatus.UNSUPPORTED_DOF) == 1 : stub.text();
        System.out.println("RigBuilderCheck OK");
    }
}
