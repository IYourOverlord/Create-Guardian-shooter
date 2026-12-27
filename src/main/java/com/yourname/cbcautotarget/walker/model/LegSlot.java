package com.yourname.cbcautotarget.walker.model;

public record LegSlot(Side side, int index) {
    public LegSlot {
        if (side == null || index < 1) throw new IllegalArgumentException("leg slot: needs a side and a number from 1");
    }
}
