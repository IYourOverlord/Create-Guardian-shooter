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
        Ground tall = new Ground((x, y, z) -> y < 0 || x >= 18 && y < 30, 1, 6);
        int[] aim = PathPlanner.nearest(10, 0, 0, 0, 6, (x, z) -> Double.isNaN(tall.cellStep(x, z, 2, 0, 8, 8, 2)));
        assert aim[0] < 10 && aim[1] == 0 : "goal inside a wall was not moved out " + aim[0] + "," + aim[1];
        int[] asked = {0};
        p = PathPlanner.plan(0, 0, 0, 0, aim[0], aim[1], (fx, fz, fh, tx, tz) -> {
            asked[0]++;
            return tall.cellStep(tx, tz, 2, fh, 1, 1, 2);
        }, 2500, 2.0);
        end = p.get(p.size() - 1);
        assert end[0] == aim[0] && end[1] == aim[1] && asked[0] < 500 : "goal in a wall: " + asked[0] + " checks";
        System.out.println("GroundCheck OK");
    }
}
