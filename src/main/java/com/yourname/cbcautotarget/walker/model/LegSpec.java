package com.yourname.cbcautotarget.walker.model;

import com.yourname.cbcautotarget.walker.core.V3;
import java.util.List;

public record LegSpec(LegSlot slot, V3 hip, List<JointSpec> joints, V3 tip, List<Double> segments, V3 sole) {
    public LegSpec {
        joints = List.copyOf(joints);
        segments = List.copyOf(segments);
        if (sole == null) sole = new V3(0, 1, 0);
    }

    public LegSpec(LegSlot slot, V3 hip, List<JointSpec> joints, V3 tip, List<Double> segments) {
        this(slot, hip, joints, tip, segments, null);
    }
}
