package com.yourname.cbcautotarget.util;

import java.util.function.DoubleUnaryOperator;

/** Выбор курса обхода препятствий. Чистая логика без Minecraft-классов (см. HeadingPickerCheck). */
public final class HeadingPicker {
    private static final double STEP_DEG = 20.0;
    private static final int STEPS = 8; // до ±160°

    private HeadingPicker() {}

    public record Pick(double offsetDeg, double run) {}

    /**
     * Ищет курс, ближайший к цели, у которого коридор свободен на {@code max}; если такого нет —
     * курс с самым длинным свободным пробегом (при равенстве — меньший угол и сторона {@code prefSign}).
     * ponytail: локальный выбор курса без глобального планировщика — в вогнутом тупике может крутиться на месте.
     *
     * @param runAt    свободная длина коридора (0..max) для курса yaw в градусах
     * @param prefSign +1/-1 — сторона обхода с прошлого раза (гистерезис против дёрганья)
     */
    public static Pick pick(DoubleUnaryOperator runAt, double targetYaw, double max, int prefSign) {
        Pick best = new Pick(0, runAt.applyAsDouble(targetYaw));
        if (best.run() >= max) return best;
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
