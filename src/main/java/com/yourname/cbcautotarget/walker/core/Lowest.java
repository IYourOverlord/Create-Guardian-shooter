package com.yourname.cbcautotarget.walker.core;

public final class Lowest {
    private Lowest() {}

    public static boolean[] within(double[] y, double tie) {
        double low = Double.POSITIVE_INFINITY;
        for (double v : y) low = Math.min(low, v);
        boolean[] pick = new boolean[y.length];
        for (int i = 0; i < y.length; i++) pick[i] = y[i] <= low + tie;
        return pick;
    }
}
