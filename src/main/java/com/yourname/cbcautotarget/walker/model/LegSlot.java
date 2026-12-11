package com.yourname.cbcautotarget.walker.model;

public record LegSlot(Side side, int index) {
    public LegSlot {
        if (side == null || index < 1) throw new IllegalArgumentException("слот ноги: нужны сторона и номер от 1");
    }
}
