package com.yourname.cbcautotarget.util;

import java.util.List;

public final class GroundCheck {
    static boolean platform(int x, int y, int z) {
        return x >= 10 && x <= 20 && z >= -10 && z <= 10 && y < 4;
    }

    static boolean stairs(int x, int y, int z) {
        return x >= 14 && x <= 16 && z >= -14 && z <= -11 && y < z + 15;
    }

    static List<int[]> route(boolean withStairs) {
        Ground g = new Ground((x, y, z) -> y < 0 || platform(x, y, z) || withStairs && stairs(x, y, z), 1, 8);
        return PathPlanner.plan(0, 0, 0, 0, 7, 0, (fx, fz, fh, tx, tz) -> g.cellStep(tx, tz, 2, fh, 1, 1, 0), 3000, 2.0);
    }

    public static void main(String[] a) {
        List<int[]> p = route(true);
        assert !p.isEmpty() && p.get(p.size() - 1)[0] == 7 && p.get(p.size() - 1)[1] == 0 : "no route to the platform top";
        boolean viaStairs = false;
        for (int[] w : p) viaStairs |= w[0] * 2 >= 13 && w[0] * 2 <= 17 && w[1] * 2 >= -14 && w[1] * 2 <= -10;
        assert viaStairs : "route does not use the stairs";

        p = route(false);
        int[] end = p.get(p.size() - 1);
        assert end[0] * 2 < 10 : "sheer wall: path ends on the wall " + end[0] + "," + end[1];
        assert Math.abs(end[0] * 2 - 9) <= 2 : "sheer wall: path does not close in " + end[0];

        Ground flat = new Ground((x, y, z) -> y < 0 || x >= 10 && y < 4, 1, 8);
        assert Double.isNaN(flat.surface(10, 0, 0, 1, 1)) : "4 block wall read as a step";
        assert flat.surface(9, 0, 0, 1, 1) == 0 && flat.surface(10, 0, 3, 1, 1) == 4;
        assert !flat.free(9, 0, -3) || flat.free(9, 0, 0);
        System.out.println("GroundCheck OK");
    }
}
