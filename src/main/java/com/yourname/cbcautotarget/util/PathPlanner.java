package com.yourname.cbcautotarget.util;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

public final class PathPlanner {
    public interface Grid { boolean blocked(int x, int z); }

    public interface Terrain { double step(int fx, int fz, double fh, int tx, int tz); }

    private static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};

    private PathPlanner() {}

    private static final class Node {
        final int x, z;
        Node parent;
        double g = Double.POSITIVE_INFINITY, heading, h;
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

    public static int[] nearest(int gx, int gz, int sx, int sz, int radius, Grid grid) {
        int[] best = {gx, gz};
        if (!grid.blocked(gx, gz)) return best;
        double least = Double.MAX_VALUE;
        for (int x = gx - radius; x <= gx + radius; x++)
            for (int z = gz - radius; z <= gz + radius; z++) {
                double d = Math.hypot(x - gx, z - gz) + 1e-3 * Math.hypot(x - sx, z - sz);
                if (d < least && !grid.blocked(x, z)) {
                    least = d;
                    best = new int[]{x, z};
                }
            }
        return best;
    }

    public static List<int[]> plan(int sx, int sz, double startHeading, int gx, int gz,
                                   Grid grid, int maxExpand, double turnWeight) {
        return plan(sx, sz, 0, startHeading, gx, gz, (fx, fz, fh, tx, tz) -> grid.blocked(tx, tz) ? Double.NaN : 0, maxExpand, turnWeight);
    }

    public static List<int[]> plan(int sx, int sz, double sh, double startHeading, int gx, int gz,
                                   Terrain terrain, int maxExpand, double turnWeight) {
        return new Search(sx, sz, sh, startHeading, gx, gz, terrain, maxExpand, turnWeight).run(maxExpand);
    }

    public static final class Search {
        private final Map<Long, Node> nodes = new HashMap<>();
        private final PriorityQueue<Entry> open = new PriorityQueue<>(Comparator.comparingDouble(Entry::f));
        private final Terrain step;
        private final Node start;
        private final int gx, gz, maxExpand;
        private final double turnWeight;
        private Node best;
        private double bestH;
        private int expanded;

        public Search(int sx, int sz, double sh, double startHeading, int gx, int gz,
                      Terrain terrain, int maxExpand, double turnWeight) {
            this.gx = gx;
            this.gz = gz;
            this.maxExpand = maxExpand;
            this.turnWeight = turnWeight;
            step = (fx, fz, fh, tx, tz) -> {
                double h = terrain.step(fx, fz, fh, tx, tz);
                return Double.isNaN(h) && Math.abs(tx - sx) <= 1 && Math.abs(tz - sz) <= 1 ? fh : h;
            };
            start = new Node(sx, sz);
            start.g = 0;
            start.h = sh;
            start.heading = startHeading;
            start.parent = start;
            nodes.put(key(sx, sz), start);
            open.add(new Entry(start, Math.hypot(gx - sx, gz - sz)));
            best = start;
            bestH = Math.hypot(gx - sx, gz - sz);
        }

        public List<int[]> run(int slice) {
            while (!open.isEmpty() && expanded < maxExpand && slice > 0) {
                Node cur = open.poll().n();
                if (cur.closed) continue;
                cur.closed = true;
                expanded++;
                slice--;
                if (cur.x == gx && cur.z == gz) return build(cur);
                double hc = Math.hypot(gx - cur.x, gz - cur.z);
                if (hc < bestH) { bestH = hc; best = cur; }

                for (int[] d : DIRS) {
                    int nx = cur.x + d[0], nz = cur.z + d[1];
                    double h = step.step(cur.x, cur.z, cur.h, nx, nz);
                    if (Double.isNaN(h)) continue;
                    if (d[0] != 0 && d[1] != 0 && (Double.isNaN(step.step(cur.x, cur.z, cur.h, cur.x + d[0], cur.z)) || Double.isNaN(step.step(cur.x, cur.z, cur.h, cur.x, cur.z + d[1])))) continue;
                    Node nb = nodes.computeIfAbsent(key(nx, nz), k -> new Node(nx, nz));
                    if (nb.closed) continue;
                    Node from = cur;
                    if (cur.parent != cur) {
                        double line = line(cur.parent, nb, step);
                        if (!Double.isNaN(line)) {
                            from = cur.parent;
                            h = line;
                        }
                    }
                    double ang = Math.atan2(nb.z - from.z, nb.x - from.x);
                    double ng = from.g + Math.hypot(nb.x - from.x, nb.z - from.z)
                            + turnWeight * Math.abs(wrap(ang - from.heading));
                    if (ng < nb.g) {
                        nb.g = ng;
                        nb.parent = from;
                        nb.heading = ang;
                        nb.h = h;
                        open.add(new Entry(nb, ng + Math.hypot(gx - nb.x, gz - nb.z)));
                    }
                }
            }
            if (!open.isEmpty() && expanded < maxExpand) return null;
            return best == start ? List.of() : build(best);
        }
    }

    private static double line(Node a, Node b, Terrain step) {
        int steps = (int) Math.ceil(Math.hypot(b.x - a.x, b.z - a.z) * 2), px = a.x, pz = a.z;
        double h = a.h;
        for (int i = 1; i <= steps; i++) {
            double t = (double) i / steps;
            int x = (int) Math.round(a.x + (b.x - a.x) * t), z = (int) Math.round(a.z + (b.z - a.z) * t);
            if (x == px && z == pz) continue;
            h = step.step(px, pz, h, x, z);
            if (Double.isNaN(h)) return h;
            px = x;
            pz = z;
        }
        return h;
    }

    private static List<int[]> build(Node end) {
        List<int[]> out = new ArrayList<>();
        for (Node n = end; n.parent != n; n = n.parent) out.add(0, new int[]{n.x, n.z});
        return out;
    }
}
