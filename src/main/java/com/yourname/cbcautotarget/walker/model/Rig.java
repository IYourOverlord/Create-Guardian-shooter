package com.yourname.cbcautotarget.walker.model;

import com.yourname.cbcautotarget.walker.core.V3;
import java.util.List;

public record Rig(List<LegSpec> legs, V3 bodySize) {
    public Rig {
        legs = List.copyOf(legs);
    }
}
