package com.yourname.cbcautotarget.walker.model;

import com.yourname.cbcautotarget.walker.core.V3;

public record JointSpec(int order, V3 axis, V3 point, double zeroAngle, double minAngle, double maxAngle, double maxSpeed) {
    // ponytail: one stop measured on rk2 (|q| about 2.4 to 2.48 rad) for every rig; upgrade path is the limit read from the motor itself
    public static final double STOP = 2.4;

    @Override
    public double minAngle() {
        return Math.min(zeroAngle, Math.max(minAngle, -STOP));
    }

    @Override
    public double maxAngle() {
        return Math.max(zeroAngle, Math.min(maxAngle, STOP));
    }
}
