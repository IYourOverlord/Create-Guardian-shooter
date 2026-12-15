package com.yourname.cbcautotarget.walker.core;

public final class Anchor {
    private static final int LOST_TICKS = 2;
    private static final int FAR_TICKS = 12;
    private static final double FAR_MARGIN = 0.35;

    private final int[] lost, far;
    private final boolean rigid;

    // ponytail: 2 ticks, 12 ticks and 0.35 block are starting values; tune them from the trace
    public Anchor(int legs, boolean rigid) {
        lost = new int[legs];
        far = new int[legs];
        this.rigid = rigid;
    }

    public boolean hold(int i, boolean contact, double over) {
        lost[i] = contact ? 0 : Math.min(LOST_TICKS, lost[i] + 1);
        far[i] = over > FAR_MARGIN ? Math.min(FAR_TICKS, far[i] + 1) : 0;
        return lost[i] < LOST_TICKS && !(rigid && far[i] >= FAR_TICKS);
    }
}
