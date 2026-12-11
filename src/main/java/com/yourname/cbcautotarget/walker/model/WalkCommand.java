package com.yourname.cbcautotarget.walker.model;

public record WalkCommand(double vx, double vz, double omega) {
    public static final WalkCommand ZERO = new WalkCommand(0, 0, 0);
}
