package com.yourname.cbcautotarget.walker.core;

public final class JointLimiter {
    public record Limits(double smoothTime, double maxSpeed, double startSpeed, double accelRatio, double warmup, double ramp) {
        public static final Limits DEFAULT = new Limits(0.1, 14, 0.8, 10, 0.5, 2);
    }

    private final Limits limits;
    private final double min;
    private final double max;
    private double angle;
    private double filter;
    private double speed;
    private double time;

    public JointLimiter(double angle, double min, double max, Limits limits) {
        this.angle = angle;
        this.min = min;
        this.max = max;
        this.limits = limits;
    }

    public double speed() {
        return speed;
    }

    public double step(double target, double dt) {
        if (!Double.isFinite(target) || !(dt > 0)) return angle;
        time += dt;
        if (time <= limits.warmup() + 1e-9) return angle;
        double goal = max - min < 2 * Math.PI - 1e-9
                ? LegKinematics.clip(target, min, max)
                : angle + LegKinematics.wrap(target - angle);
        double want = goal;
        if (limits.smoothTime() > 0) {
            double om = 2 / limits.smoothTime(), x = om * dt;
            double exp = 1 / (1 + x + 0.48 * x * x + 0.235 * x * x * x);
            double change = angle - goal;
            double temp = (filter + om * change) * dt;
            filter = (filter - om * temp) * exp;
            want = goal + (change + temp) * exp;
        }
        double k = limits.ramp() > 0 ? LegKinematics.clip((time - limits.warmup()) / limits.ramp(), 0, 1) : 1;
        double limit = limits.startSpeed() + (limits.maxSpeed() - limits.startSpeed()) * k * k * (3 - 2 * k);
        double v = limit * dt, a = limit * limits.accelRatio() * dt * dt;
        double err = want - angle, abs = Math.abs(err);
        double wish = Math.copySign(Math.min(Math.min(v, abs), (-a + Math.sqrt(a * a + 8 * a * abs)) / 2), err);
        double move = speed * dt;
        move += LegKinematics.clip(wish - move, -a, a);
        speed = move / dt;
        angle += move;
        return angle;
    }
}
