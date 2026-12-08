package com.yourname.cbcautotarget.util;

import java.util.function.DoubleUnaryOperator;

public final class HeadingPicker {
    private static final double STEP_DEG = 20.0;
    private static final int STEPS = 8;

    private HeadingPicker() {}

    public record Pick(double offsetDeg, double run) {}

    public static Pick pick(DoubleUnaryOperator runAt, double targetYaw, double max, int prefSign) {
        return pick(runAt, targetYaw, max, prefSign, 0);
    }

    public static Pick pick(DoubleUnaryOperator runAt, double targetYaw, double max, int prefSign, double hint) {
        Pick best = new Pick(0, runAt.applyAsDouble(targetYaw));
        if (best.run() >= max) return best;
        if (hint != 0) {
            double run = runAt.applyAsDouble(targetYaw + hint);
            if (run >= max) return new Pick(hint, run);
            if (run > best.run()) best = new Pick(hint, run);
        }
        for (int i = 1; i <= STEPS; i++) {
            for (int s = 0; s < 2; s++) {
                double off = (s == 0 ? prefSign : -prefSign) * i * STEP_DEG;
                double run = runAt.applyAsDouble(targetYaw + off);
                if (run >= max) return new Pick(off, run);
                if (run > best.run()) best = new Pick(off, run);
            }
        }
        return best;
    }
}
