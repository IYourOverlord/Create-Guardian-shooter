package com.yourname.cbcautotarget.util;

import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;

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

    public static List<int[]> plan(int sx, int sz, double startHeading, int gx, int gz,
                                   Grid grid, int maxExpand, double turnWeight) {
        Long2ObjectOpenHashMap<Node> nodes = new Long2ObjectOpenHashMap<>();
        Long2ByteOpenHashMap blockedCache = new Long2ByteOpenHashMap();
        Grid blocked = (x, z) -> {
            if (Math.abs(x - sx) <= 1 && Math.abs(z - sz) <= 1) return false;
            long k = key(x, z);
            byte v = blockedCache.get(k);
            if (v == 0) blockedCache.put(k, v = (byte) (grid.blocked(x, z) ? 2 : 1));
            return v == 2;
        };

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
                if (blocked.blocked(nx, nz)) continue;
                if (d[0] != 0 && d[1] != 0 && (blocked.blocked(cur.x + d[0], cur.z) || blocked.blocked(cur.x, cur.z + d[1]))) continue;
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

    private static boolean clear(Node a, Node b, Grid blocked) {
        int steps = (int) Math.ceil(Math.hypot(b.x - a.x, b.z - a.z) * 2);
        for (int i = 1; i <= steps; i++) {
            double t = (double) i / steps;
            if (blocked.blocked((int) Math.round(a.x + (b.x - a.x) * t), (int) Math.round(a.z + (b.z - a.z) * t))) return false;
        }
        return true;
    }

    private static List<int[]> build(Node end) {
        List<int[]> out = new ArrayList<>();
        for (Node n = end; n.parent != n; n = n.parent) out.add(0, new int[]{n.x, n.z});
        return out;
    }
}
