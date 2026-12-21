package com.yourname.cbcautotarget.walker.core;

import com.yourname.cbcautotarget.walker.model.JointSpec;
import com.yourname.cbcautotarget.walker.model.LegSpec;
import com.yourname.cbcautotarget.walker.model.Rig;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class StandPose {
    public record Aligned(Rig rig, List<String> notes) {}

    private static final V3 UP = new V3(0, 1, 0);
    public static final double LEVEL = Math.toRadians(3);
    private static final double KEEP = Math.toRadians(8);
    private static final double CAP = 1.5;
    private static final double STEP = 0.1;
    private static final double[] DROPS = {0, 0.4, 0.8, 1.2, 1.6};
    private static final double GOAL = 0.6;
    private static final double MOVE_WEIGHT = 0.2;
    private static final double PROBE_LIFT = 0.5;
    private static final double SLACK_GOAL = 0.5;
    private static final double MIN_SLACK = 0.3;

    private StandPose() {}

    // ponytail: a leg without an ankle motor turns its sole only with the knee, so the foot slides at most CAP blocks sideways and drops at most the last DROPS entry on a grid to the spot where the sole is level, the step room is enough and the joints stay clear of their stops; upgrade path is solving the level-sole curve directly, or a real ankle motor
    public static Aligned align(Rig rig) {
        List<LegSpec> legs = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        for (LegSpec spec : rig.legs()) {
            String name = spec.slot().side() + " " + spec.slot().index();
            double was = tilt(spec.sole()), slack0 = slack(spec);
            if (was <= LEVEL && slack0 >= MIN_SLACK) {
                legs.add(spec);
                continue;
            }
            LegKinematics kin = new LegKinematics(spec);
            double[] q0 = GaitEngine.zero(spec);
            V3 tip = spec.tip();
            LegSpec best = null;
            double bestScore = Double.NEGATIVE_INFINITY, bestRoom = 0, bestMove = 0;
            int n = (int) Math.round(CAP / STEP);
            for (double drop : DROPS)
                for (int ix = -n; ix <= n; ix++)
                    for (int iz = -n; iz <= n; iz++) {
                        double move = Math.hypot(Math.hypot(ix * STEP, iz * STEP), drop);
                        if (Math.hypot(ix * STEP, iz * STEP) > CAP + 1e-9) continue;
                        LegKinematics.Solution s = kin.solve(new V3(tip.x() + ix * STEP, tip.y() - drop, tip.z() + iz * STEP), UP, q0);
                        if (!s.reached() || tilt(kin.fk(s.angles()).sole()) > LEVEL) continue;
                        LegSpec moved = moved(spec, kin, s.angles());
                        double slack = slack(moved);
                        if (was <= LEVEL && slack <= slack0) continue;
                        if (GOAL + Math.min(slack, SLACK_GOAL) - MOVE_WEIGHT * move <= bestScore) continue;
                        double room = room(moved);
                        double score = Math.min(room, GOAL) + Math.min(slack, SLACK_GOAL) - MOVE_WEIGHT * move;
                        if (room >= GaitEngine.MIN_RADIUS && score > bestScore) {
                            best = moved;
                            bestScore = score;
                            bestRoom = room;
                            bestMove = move;
                        }
                    }
            if (best == null) {
                legs.add(spec);
                notes.add(String.format(Locale.ROOT, "%s: стопа наклонена на %.0f°, рядом нет достижимой позы с ровной стопой", name, Math.toDegrees(was)));
                continue;
            }
            legs.add(best);
            notes.add(String.format(Locale.ROOT, "%s: стопа наклонена на %.0f°, выровнена, сдвиг %.2f, запас шага %.2f, запас до упора %.2f>%.2f", name, Math.toDegrees(was), bestMove, bestRoom, slack0, slack(best)));
        }
        return new Aligned(new Rig(legs, rig.bodySize()), notes);
    }

    public static boolean tilted(Rig rig) {
        return rig.legs().stream().anyMatch(l -> tilt(l.sole()) > KEEP);
    }

    public static boolean cramped(Rig rig) {
        return rig.legs().stream().anyMatch(l -> slack(l) < MIN_SLACK);
    }

    static double slack(LegSpec leg) {
        double s = Double.MAX_VALUE;
        for (JointSpec j : leg.joints()) s = Math.min(s, Math.min(j.zeroAngle() - j.minAngle(), j.maxAngle() - j.zeroAngle()));
        return s;
    }

    static double tilt(V3 sole) {
        return Math.acos(Math.max(-1, Math.min(1, sole.unit().dot(UP))));
    }

    private static LegSpec moved(LegSpec spec, LegKinematics kin, double[] q) {
        LegKinematics.Pose pose = kin.fk(q);
        List<JointSpec> joints = new ArrayList<>();
        for (int i = 0; i < q.length; i++) {
            JointSpec j = spec.joints().get(i);
            joints.add(new JointSpec(j.order(), pose.axes()[i], pose.points()[i], q[i], j.minAngle(), j.maxAngle(), j.maxSpeed()));
        }
        return new LegSpec(spec.slot(), spec.hip(), joints, pose.tip(), spec.segments(), pose.sole().unit());
    }

    private static double room(LegSpec leg) {
        LegKinematics kin = new LegKinematics(leg);
        double[] q = GaitEngine.zero(leg);
        return Math.min(GaitEngine.radius(kin, leg.tip(), q, 0), GaitEngine.radius(kin, leg.tip(), q, PROBE_LIFT));
    }
}
