package com.yourname.cbcautotarget.util;

public final class HeadingPickerCheck {
    public static void main(String[] a) {
        assert HeadingPicker.pick(y -> 10, 0, 10, 1).offsetDeg() == 0;
        java.util.function.DoubleUnaryOperator tree = y -> Math.abs(y) <= 30 ? 2 : 10;
        assert HeadingPicker.pick(tree, 0, 10, 1).offsetDeg() == 40;
        assert HeadingPicker.pick(tree, 0, 10, -1).offsetDeg() == -40;
        java.util.function.DoubleUnaryOperator wall = y -> y == 100 ? 5 : 1;
        assert HeadingPicker.pick(wall, 0, 10, 1).offsetDeg() == 100;
        assert HeadingPicker.pick(y -> 1, 0, 10, 1).offsetDeg() == 0;
        int[] n = {0};
        HeadingPicker.Pick hp = HeadingPicker.pick(y -> { n[0]++; return Math.abs(y) <= 30 ? 2 : 10; }, 0, 10, -1, 40);
        assert hp.offsetDeg() == 40 && n[0] == 2;
        System.out.println("HeadingPickerCheck OK");
    }
}
