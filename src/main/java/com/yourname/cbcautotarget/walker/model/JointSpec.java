package com.yourname.cbcautotarget.walker.model;

import com.yourname.cbcautotarget.walker.core.V3;

public record JointSpec(int order, V3 axis, V3 point, double zeroAngle, double minAngle, double maxAngle, double maxSpeed) {}
