package com.yourname.cbcautotarget.util;

import java.util.HashMap;
import java.util.Map;

public final class Ground {
    public interface Solid { boolean at(int x, int y, int z); }

    private final Solid solid;
    private final double floor, band;
    private final Map<Long, Boolean> cache = new HashMap<>();
    private record Step(int cx, int cz, int cell, double from, double up, double down, int r) {}
    private final Map<Step, Double> steps = new HashMap<>();

    public Ground(Solid solid, double floor, double band) {
        this.solid = solid;
        this.floor = floor;
        this.band = band;
    }

    private boolean solid(int x, int y, int z) {
        return cache.computeIfAbsent(((long) x & 0x3FFFFFF) << 38 | ((long) z & 0x3FFFFFF) << 12 | (y + 2048 & 0xFFF), k -> solid.at(x, y, z));
    }

    // ponytail: whole-block tops only, so slabs and stairs read as full blocks; upgrade path is collision-shape heights
    public double surface(double x, double z, double from, double up, double down) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        for (int y = (int) Math.floor(from + up + 1e-6); y >= (int) Math.ceil(from - down - 1e-6); y--)
            if (solid(bx, y - 1, bz) && !solid(bx, y, bz)) return y;
        return Double.NaN;
    }

    public boolean free(double x, double z, double at) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        for (int y = (int) Math.floor(at + floor); y < at + band; y++)
            if (solid(bx, y, bz)) return false;
        return true;
    }

    public double cellStep(int cx, int cz, int cell, double from, double up, double down, int r) {
        return steps.computeIfAbsent(new Step(cx, cz, cell, from, up, down, r), k -> measure(cx, cz, cell, from, up, down, r));
    }

    private double measure(int cx, int cz, int cell, double from, double up, double down, int r) {
        double s = Double.NaN;
        int lo = cx * cell - cell / 2, lz = cz * cell - cell / 2;
        for (int i = 0; i < cell; i++)
            for (int j = 0; j < cell; j++) {
                double v = surface(lo + i, lz + j, from, up, down);
                if (!Double.isNaN(v) && !(v <= s)) s = v;
            }
        if (Double.isNaN(s)) return s;
        for (int x = (cx - r) * cell - cell / 2; x < (cx + r + 1) * cell - cell / 2; x++)
            for (int z = (cz - r) * cell - cell / 2; z < (cz + r + 1) * cell - cell / 2; z++)
                if (!free(x, z, s)) return Double.NaN;
        return s;
    }
}
