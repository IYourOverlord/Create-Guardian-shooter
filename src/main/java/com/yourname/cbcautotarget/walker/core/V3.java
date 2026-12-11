package com.yourname.cbcautotarget.walker.core;

public record V3(double x, double y, double z) {
    public V3 add(V3 o) {
        return new V3(x + o.x, y + o.y, z + o.z);
    }

    public V3 sub(V3 o) {
        return new V3(x - o.x, y - o.y, z - o.z);
    }

    public V3 mul(double k) {
        return new V3(x * k, y * k, z * k);
    }

    public double dot(V3 o) {
        return x * o.x + y * o.y + z * o.z;
    }

    public V3 cross(V3 o) {
        return new V3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x);
    }

    public double len() {
        return Math.sqrt(dot(this));
    }

    public V3 unit() {
        double n = len();
        return n < 1e-9 ? this : mul(1 / n);
    }

    public V3 across(V3 axis) {
        return sub(axis.mul(dot(axis)));
    }

    public V3 rotate(V3 axis, double angle) {
        double c = Math.cos(angle), s = Math.sin(angle);
        return mul(c).add(axis.cross(this).mul(s)).add(axis.mul(axis.dot(this) * (1 - c)));
    }
}
