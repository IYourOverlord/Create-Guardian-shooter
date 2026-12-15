package com.yourname.cbcautotarget.walker.core;

public final class PinRule {
    public static final double MAX_GAP = 0.1;
    public static final int MIN_PINS = 3;

    private PinRule() {}

    public static boolean place(boolean stance, boolean contact, boolean safe, double gap) {
        return stance && contact && safe && gap <= MAX_GAP;
    }

    public static boolean keep(boolean stance, boolean safe, int pinned) {
        return stance && (safe || pinned >= MIN_PINS);
    }
}
