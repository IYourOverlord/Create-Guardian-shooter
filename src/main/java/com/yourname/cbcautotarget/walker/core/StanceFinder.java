package com.yourname.cbcautotarget.walker.core;

import com.yourname.cbcautotarget.walker.model.LegSpec;
import com.yourname.cbcautotarget.walker.model.Rig;
import java.util.ArrayList;
import java.util.List;

public final class StanceFinder {
    private static final V3 UP = new V3(0, 1, 0);
    private static final double STEP = 0.25, CAP = 1.3, LAMBDA = 0.04, SPAN = 0.6, YSTEP = 0.5;

    private StanceFinder() {}

    // ponytail: one common height and an independent out-distance per leg, scored on a coarse grid with the closed-form reach test; upgrade path is a joint search over the whole stance
    public static List<V3> find(Rig rig, double lift, double climb) {
        int n = rig.legs().size();
        LegKinematics[] kin = new LegKinematics[n];
        double[][] q = new double[n][];
        V3[] dir = new V3[n];
        double[] scan = new double[n];
        double y0 = 0, reach = Double.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            LegSpec l = rig.legs().get(i);
            kin[i] = new LegKinematics(l);
            q[i] = GaitEngine.zero(l);
            V3 d = l.tip().sub(l.hip());
            scan[i] = Math.hypot(d.x(), d.z());
            dir[i] = scan[i] < 0.3 ? new V3(0, 0, l.hip().z() < 0 ? -1 : 1) : new V3(d.x() / scan[i], 0, d.z() / scan[i]);
            y0 += l.tip().y() / n;
            reach = Math.min(reach, kin[i].reach());
        }
        double c = Math.max(climb, 1), wr = Math.min(2.5, 0.42 * reach), wl = 0.8 * wr;
        double best = -1e9, bestY = y0;
        double[] bestOut = new double[n];
        for (double y = y0 - SPAN * reach; y <= y0 + SPAN * reach + 1e-9; y += YSTEP) {
            double worst = 1e9;
            double[] out = new double[n];
            for (int i = 0; i < n && worst > best; i++) {
                double bi = -1e9;
                for (double o = Math.max(1, 0.4 * scan[i]); o <= 1.1 * scan[i] + 1e-9; o += STEP) {
                    V3 s = rig.legs().get(i).hip().add(dir[i].mul(o)).add(new V3(0, y - rig.legs().get(i).hip().y(), 0));
                    double m1 = ring(kin[i], q[i], s, 0, wr, wr);
                    if (m1 <= 0) continue;
                    double[] m = {m1, ring(kin[i], q[i], s, lift, wl, wl), Math.min(ring(kin[i], q[i], s, c / 2, wl, wl), ring(kin[i], q[i], s, -c / 2, wl, wl)),
                            line(kin[i], q[i], s, 1, c + lift), line(kin[i], q[i], s, -1, c * 1.25)};
                    double lo = 1e9, sum = 0;
                    for (double v : m) {
                        lo = Math.min(lo, v);
                        sum += v / m.length;
                    }
                    double sc = lo + 0.1 * sum - LAMBDA * (Math.abs(y - rig.legs().get(i).tip().y()) + 0.5 * Math.abs(o - scan[i]));
                    if (sc > bi) {
                        bi = sc;
                        out[i] = o;
                    }
                }
                worst = Math.min(worst, bi);
            }
            if (worst > best) {
                best = worst;
                bestY = y;
                bestOut = out;
            }
        }
        List<V3> res = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            V3 h = rig.legs().get(i).hip();
            res.add(bestOut[i] == 0 ? rig.legs().get(i).tip() : new V3(h.x() + dir[i].x() * bestOut[i], bestY, h.z() + dir[i].z() * bestOut[i]));
        }
        return res;
    }

    private static double ring(LegKinematics k, double[] q, V3 s, double dy, double want, double norm) {
        double cap = want * CAP, best = cap;
        if (!k.reaches(s.add(new V3(0, dy, 0)), UP, q)) return 0;
        for (int d = 0; d < 8 && best > 0; d++) {
            double a = Math.PI * d / 4, cx = Math.cos(a), cz = Math.sin(a), r = 0;
            while (r + STEP <= best + 1e-9 && k.reaches(s.add(new V3((r + STEP) * cx, dy, (r + STEP) * cz)), UP, q)) r += STEP;
            best = Math.min(best, r);
        }
        return Math.min(CAP, best / norm);
    }

    private static double line(LegKinematics k, double[] q, V3 s, double sgn, double need) {
        double r = 0;
        while (r + STEP <= need * CAP + 1e-9 && k.reaches(s.add(new V3(0, sgn * (r + STEP), 0)), UP, q)) r += STEP;
        return Math.min(CAP, r / need);
    }
}
