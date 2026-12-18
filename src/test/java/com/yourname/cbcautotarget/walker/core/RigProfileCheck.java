package com.yourname.cbcautotarget.walker.core;

public final class RigProfileCheck {
    public static void main(String[] a) {
        V3[] feet = {new V3(2, -5, -3), new V3(-2, -5, -3), new V3(2, -5, 3), new V3(-2, -5, 3)};
        RigProfile p = RigProfile.of(feet, new V3(0, 0, 0), 10, new double[]{1, 1, 1, 1}, 2);
        assert p.shiftFor(0, 2.5) > 0 : "zero weight_shift was not raised for a symmetric stance";
        assert p.shiftFor(0, 0.1) <= 0.1 : "cap ignored";
        assert p.shiftFor(2.5, 2.5) == 2.5 : "configured value lowered";
        RigProfile three = RigProfile.of(new V3[]{feet[0], feet[1], feet[2]}, new V3(0, 0, 0), 10, new double[]{1, 1, 1}, 2);
        assert three.shiftFor(1.5, 2.5) == 1.5 : "NaN shift must keep the configured value";
    }
}
