package com.yourname.cbcautotarget.util;

import java.util.List;

/** Самопроверка планировщика: скомпилировать с PathPlanner и запустить с -ea (без фреймворков). */
public final class PathPlannerCheck {
    public static void main(String[] a) {
        // чисто: одна прямая до цели
        List<int[]> p = PathPlanner.plan(0, 0, 0, 10, 0, (x, z) -> false, 500, 2.0);
        assert p.size() == 1 && p.get(0)[0] == 10 && p.get(0)[1] == 0;

        // стена x=5, z∈[-20,15], проём на z=16..20: обязаны пройти проём, каждый отрезок свободен
        PathPlanner.Grid wall = (x, z) -> x == 5 && z >= -20 && z <= 15;
        p = PathPlanner.plan(0, 0, 0, 10, 0, wall, 3000, 2.0);
        assert !p.isEmpty() && p.get(p.size() - 1)[0] == 10 && p.get(p.size() - 1)[1] == 0;
        int px = 0, pz = 0;
        boolean crossed = false;
        for (int[] w : p) {
            for (int i = 0; i <= 200; i++) {
                double t = i / 200.0;
                assert !wall.blocked((int) Math.round(px + (w[0] - px) * t), (int) Math.round(pz + (w[1] - pz) * t));
            }
            crossed |= px < 5 && w[0] >= 5;
            px = w[0]; pz = w[1];
        }
        assert crossed;

        // цель в замурованной клетке: частичный путь, ближе к цели, чем старт
        PathPlanner.Grid box = (x, z) -> Math.abs(x - 10) <= 1 && Math.abs(z) <= 1;
        p = PathPlanner.plan(0, 0, 0, 10, 0, box, 500, 2.0);
        assert !p.isEmpty() && Math.hypot(10 - p.get(p.size() - 1)[0], p.get(p.size() - 1)[1]) < 10;

        // цель сзади: путь не ломается, итог — цель
        p = PathPlanner.plan(0, 0, 0, -8, 0, (x, z) -> false, 500, 2.0);
        assert p.get(p.size() - 1)[0] == -8;
        System.out.println("PathPlannerCheck OK");
    }
}
