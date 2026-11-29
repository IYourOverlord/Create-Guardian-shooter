package com.yourname.cbcautotarget.util;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * Построение пути для машины, которая умеет только ехать прямо и вращаться на месте: Theta* на сетке,
 * путь — ломаная из прямых отрезков, цена = длина + штраф за поворот на месте в каждой вершине.
 * Чистая логика без Minecraft-классов (см. PathPlannerCheck).
 * ponytail: сетка 2D, обратный ход в пути не используется; потолок — maxExpand узлов, дальше возвращается
 * частичный путь к узлу, ближайшему к цели (в большом вогнутом тупике перестроится на следующем вызове).
 */
public final class PathPlanner {
    public interface Grid { boolean blocked(int x, int z); }

    private static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};

    private PathPlanner() {}

    private static final class Node {
        final int x, z;
        Node parent;
        double g = Double.POSITIVE_INFINITY, heading;
        boolean closed;
        Node(int x, int z) { this.x = x; this.z = z; }
    }

    private record Entry(Node n, double f) {}

    private static long key(int x, int z) { return ((long) x << 32) ^ (z & 0xffffffffL); }

    private static double wrap(double a) {
        while (a > Math.PI) a -= 2 * Math.PI;
        while (a < -Math.PI) a += 2 * Math.PI;
        return a;
    }

    /**
     * @param startHeading курс в начале, рад, atan2(dz, dx) в осях сетки
     * @param turnWeight   цена поворота на месте в клетках на радиан (отношение скорости хода к скорости вращения)
     * @return вершины ломаной без стартовой; пусто — двигаться некуда
     */
    public static List<int[]> plan(int sx, int sz, double startHeading, int gx, int gz,
                                   Grid grid, int maxExpand, double turnWeight) {
        Map<Long, Node> nodes = new HashMap<>();
        Map<Long, Boolean> blockedCache = new HashMap<>();
        // стартовая окрестность считается проходимой: машина уже стоит там, где её зазор мог быть нарушен
        java.util.function.BiPredicate<Integer, Integer> blocked = (x, z) ->
                !(Math.abs(x - sx) <= 1 && Math.abs(z - sz) <= 1)
                        && blockedCache.computeIfAbsent(key(x, z), k -> grid.blocked(x, z));

        Node start = new Node(sx, sz);
        start.g = 0;
        start.heading = startHeading;
        start.parent = start;
        nodes.put(key(sx, sz), start);
        PriorityQueue<Entry> open = new PriorityQueue<>(Comparator.comparingDouble(Entry::f));
        open.add(new Entry(start, Math.hypot(gx - sx, gz - sz)));
        Node best = start;
        double bestH = Math.hypot(gx - sx, gz - sz);

        int expanded = 0;
        while (!open.isEmpty() && expanded < maxExpand) {
            Node cur = open.poll().n();
            if (cur.closed) continue;
            cur.closed = true;
            expanded++;
            if (cur.x == gx && cur.z == gz) return build(cur);
            double hc = Math.hypot(gx - cur.x, gz - cur.z);
            if (hc < bestH) { bestH = hc; best = cur; }

            for (int[] d : DIRS) {
                int nx = cur.x + d[0], nz = cur.z + d[1];
                if (blocked.test(nx, nz)) continue;
                if (d[0] != 0 && d[1] != 0 && (blocked.test(cur.x + d[0], cur.z) || blocked.test(cur.x, cur.z + d[1]))) continue;
                Node nb = nodes.computeIfAbsent(key(nx, nz), k -> new Node(nx, nz));
                if (nb.closed) continue;
                Node from = cur;
                if (cur.parent != cur && clear(cur.parent, nb, blocked)) from = cur.parent;
                double ang = Math.atan2(nb.z - from.z, nb.x - from.x);
                double ng = from.g + Math.hypot(nb.x - from.x, nb.z - from.z)
                        + turnWeight * Math.abs(wrap(ang - from.heading));
                if (ng < nb.g) {
                    nb.g = ng;
                    nb.parent = from;
                    nb.heading = ang;
                    open.add(new Entry(nb, ng + Math.hypot(gx - nb.x, gz - nb.z)));
                }
            }
        }
        return best == start ? List.of() : build(best);
    }

    private static boolean clear(Node a, Node b, java.util.function.BiPredicate<Integer, Integer> blocked) {
        int steps = (int) Math.ceil(Math.hypot(b.x - a.x, b.z - a.z) * 2);
        for (int i = 1; i <= steps; i++) {
            double t = (double) i / steps;
            if (blocked.test((int) Math.round(a.x + (b.x - a.x) * t), (int) Math.round(a.z + (b.z - a.z) * t))) return false;
        }
        return true;
    }

    private static List<int[]> build(Node end) {
        List<int[]> out = new ArrayList<>();
        for (Node n = end; n.parent != n; n = n.parent) out.add(0, new int[]{n.x, n.z});
        return out;
    }
}
