package com.yourname.cbcautotarget.walker.core;

public final class SelfCheck {
    public static void main(String[] args) {
        if (Math.abs(Math.hypot(3, 4) - 5) > 1e-9) throw new AssertionError("hypot");
        System.out.println("walker-check ok");
    }
}
