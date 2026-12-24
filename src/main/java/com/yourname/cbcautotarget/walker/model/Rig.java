package com.yourname.cbcautotarget.walker.model;

import com.yourname.cbcautotarget.walker.core.V3;
import java.util.List;

public record Rig(List<LegSpec> legs, V3 bodySize) {
    public Rig {
        legs = List.copyOf(legs);
    }

    private static final double SOLE_FACES = 1;
    public static final double SAVED_TOL = 0.5;

    public boolean fits(Rig scan, double posTol) {
        if (legs.size() != scan.legs.size()) return false;
        for (int i = 0; i < legs.size(); i++) {
            LegSpec a = legs.get(i), b = scan.legs.get(i);
            if (!a.slot().equals(b.slot()) || a.joints().size() != b.joints().size()) return false;
            double[] q = b.joints().stream().mapToDouble(JointSpec::zeroAngle).toArray();
            var pose = new com.yourname.cbcautotarget.walker.core.LegKinematics(a).fk(q);
            for (int j = 0; j < q.length; j++)
                if (pose.points()[j].sub(b.joints().get(j).point()).len() > posTol) return false;
            V3 last = b.joints().get(q.length - 1).point();
            if (Math.abs(pose.tip().sub(pose.points()[q.length - 1]).len() - b.tip().sub(last).len()) > SOLE_FACES) return false;
        }
        return true;
    }

    public boolean similar(Rig o, double angleTol, double posTol) {
        if (legs.size() != o.legs.size()) return false;
        for (int i = 0; i < legs.size(); i++) {
            LegSpec a = legs.get(i), b = o.legs.get(i);
            if (!a.slot().equals(b.slot()) || a.joints().size() != b.joints().size() || a.tip().sub(b.tip()).len() > posTol) return false;
            for (int j = 0; j < a.joints().size(); j++)
                if (Math.abs(com.yourname.cbcautotarget.walker.core.LegKinematics.wrap(a.joints().get(j).zeroAngle() - b.joints().get(j).zeroAngle())) > angleTol) return false;
        }
        return true;
    }
}
