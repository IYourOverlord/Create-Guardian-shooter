package com.yourname.cbcautotarget.walker.core;

import com.yourname.cbcautotarget.walker.model.LegSlot;
import com.yourname.cbcautotarget.walker.model.PresetDef;
import com.yourname.cbcautotarget.walker.model.Side;
import java.util.List;

public final class PresetFitter {
    private static final double REF_REACH = 6;
    private static final int SAMPLES = 200;

    public static String defaultName(int legs) {
        return switch (legs) {
            case 2 -> "biped_walk";
            case 4 -> "quad_trot";
            case 6 -> "hex_tripod";
            case 8 -> "octo_tetrapod";
            default -> "";
        };
    }

    public static double phase(PresetDef p, LegSlot slot) {
        for (PresetDef.SlotPhase s : p.slots())
            if (s.slot().equals(slot)) return s.phase();
        return (slot.index() - 1 + (slot.side() == Side.RIGHT ? 1 : 0)) % 2 * 0.5;
    }

    // ponytail: motor speed is not part of the cadence, JointLimiter caps it; upgrade path is JointSpec.maxSpeed from the scan
    public static double cycle(PresetDef p, double reach, double speed) {
        double k = Math.max(0.2, Math.min(2, p.speed() * speed));
        return p.cycleSeconds() * Math.sqrt(reach / REF_REACH) / k;
    }

    // ponytail: mean hip point stands in for the centre of mass and feet are taken at their stand; upgrade path is Sable mass data
    public static double margin(List<V3> feet, double[] phases, double swing, V3 com) {
        double margin = Double.MAX_VALUE;
        for (int t = 0; t < SAMPLES; t++) {
            V3[] on = new V3[feet.size()];
            int n = 0;
            for (int i = 0; i < phases.length; i++)
                if (((t + 0.5) / SAMPLES + phases[i]) % 1 >= swing) on[n++] = feet.get(i);
            if (n < 3) return Double.NaN;
            for (int i = 0; i < n; i++)
                for (int j = 0; j < n; j++) {
                    double ex = on[j].x() - on[i].x(), ez = on[j].z() - on[i].z(), len = Math.hypot(ex, ez);
                    if (len < 1e-9) continue;
                    boolean edge = true;
                    for (int k = 0; k < n; k++) edge &= ex * (on[k].z() - on[i].z()) - ez * (on[k].x() - on[i].x()) >= -1e-9;
                    if (edge) margin = Math.min(margin, (ex * (com.z() - on[i].z()) - ez * (com.x() - on[i].x())) / len);
                }
        }
        return margin;
    }
}
