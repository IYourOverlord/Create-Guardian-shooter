package com.yourname.cbcautotarget.walker.core;

import com.yourname.cbcautotarget.walker.model.JointSpec;
import com.yourname.cbcautotarget.walker.model.LegSlot;
import com.yourname.cbcautotarget.walker.model.LegSpec;
import com.yourname.cbcautotarget.walker.model.PresetDef;
import com.yourname.cbcautotarget.walker.model.Rig;
import com.yourname.cbcautotarget.walker.model.Side;
import java.util.List;

public final class StandPoseCheck {
    private static LegSpec leg(Side side, int index, double[][] j, V3 hip, V3 tip, String kind, double angle) {
        JointSpec[] js = new JointSpec[3];
        for (int k = 0; k < 3; k++)
            js[k] = new JointSpec(k + 1, new V3(j[k][0], j[k][1], j[k][2]), new V3(j[k][3], j[k][4], j[k][5]), j[k][6], -Math.PI, Math.PI, 0);
        V3 pitch = js[2].axis(), roll = pitch.cross(new V3(0, 1, 0)).unit(), up = new V3(0, 1, 0);
        V3 sole = switch (kind) {
            case "pitch" -> up.rotate(pitch, angle);
            case "roll" -> up.rotate(roll, angle);
            default -> up;
        };
        return new LegSpec(new LegSlot(side, index), hip, List.of(js), tip, List.of(1.0, 3.0, 2.5), sole);
    }

    public static void main(String[] a) {
        Rig rig = new Rig(List.of(
                leg(Side.LEFT, 1, new double[][]{{9e-09,-1.0,3e-09,1.000000185,-2.000000374,-1.000000196,-0.725813786},{0.66374433,-1.2965e-05,0.747959533,0.998800104,-3.00161926,-0.999217723,1.604333554},{0.670604641,-0.000327078,0.741814875,3.205837331,-2.911694563,-2.996772098,-2.218285908}}, new V3(1.000000185, -2.000000374, -1.000000196), new V3(2.135114544, -4.953448011, -2.030621126), "pitch", 0.5),
                leg(Side.LEFT, 2, new double[][]{{8e-09,-1.0,-1.2e-08,-1.00000019,-2.000000374,-1.000000196,1.678959129},{-0.994156087,0.000143154,-0.107952095,-1.000232636,-3.000603876,-0.999478636,-1.597406888},{-0.994948653,0.004428833,-0.100287405,-0.703540281,-2.928123172,-3.971870387,2.084880696}}, new V3(-1.00000019, -2.000000374, -1.000000196), new V3(-0.833715798, -5.136599328, -2.806912314), "pitch", -0.3),
                leg(Side.RIGHT, 1, new double[][]{{9e-09,-1.0,3e-09,1.000000182,-2.000000379,1.000000182,1.165666101},{-0.919051012,0.00024207,0.394138527,0.999404241,-3.0006538,0.999625248,1.589260094},{-0.919235409,0.004756625,0.393679612,2.175520113,-2.95116484,3.75088237,-1.642504732}}, new V3(1.000000182, -2.000000379, 1.000000182), new V3(2.113155442, -5.447242808, 3.631498659), "roll", 0.5),
                leg(Side.RIGHT, 2, new double[][]{{8e-09,-1.0,-1.2e-08,-1.000000193,-2.000000379,1.000000182,-0.624761232},{0.584903631,-9.8e-07,0.811102794,-0.999785121,-3.001035879,0.999819696,-1.515171232},{0.584448463,-6.9065e-05,0.811430829,-3.432181743,-3.174535254,2.752107664,0.582756874}}, new V3(-1.000000193, -2.000000379, 1.000000182), new V3(-4.493564142, -4.769168871, 3.516499548), "none", 0)),
                new V3(3, 3, 3));
        StandPose.Aligned out = StandPose.align(rig);
        PresetDef p = new PresetDef(1, "quad_crawl", 4, List.of(), 0.78, 0.95, 1, 0.5, 1.6, 2.5, 1.25, 0.4, true, true, 1);
        assert out.notes().size() == 3 : "expected a note for each tilted leg: " + out.notes();
        for (int i = 0; i < 2; i++) {
            LegSpec was = rig.legs().get(i), now = out.rig().legs().get(i);
            LegKinematics before = new LegKinematics(was), after = new LegKinematics(now);
            double[] q = GaitEngine.zero(now);
            assert StandPose.tilt(was.sole()) > StandPose.LEVEL : "scenario leg " + i + " is not tilted";
            assert StandPose.tilt(now.sole()) <= StandPose.LEVEL : "sole still tilted: " + Math.toDegrees(StandPose.tilt(now.sole())) + " leg " + i;
            assert Math.abs(now.tip().y() - was.tip().y()) < 1e-6 : "foot height changed, leg " + i;
            assert Math.hypot(now.tip().x() - was.tip().x(), now.tip().z() - was.tip().z()) <= 1 + 1e-6 : "foot moved too far, leg " + i;
            assert after.fk(q).tip().sub(now.tip()).len() < 1e-6 : "zero angles do not reproduce the tip, leg " + i;
            assert StandPose.tilt(after.fk(q).sole()) <= StandPose.LEVEL : "zero angles do not reproduce the level sole, leg " + i;
            for (double d : new double[]{0.3, -0.4}) {
                double[] r = {q[0] + d, q[1] - d / 2, q[2] + d / 3};
                assert before.fk(r).tip().sub(after.fk(r).tip()).len() < 1e-6 : "re-zeroed leg moves differently from the scanned one, leg " + i;
                assert before.fk(r).sole().sub(after.fk(r).sole()).len() < 1e-6 : "re-zeroed sole turns differently, leg " + i;
            }
        }
        assert out.rig().legs().get(2) == rig.legs().get(2) : "a sole that no knee can level must stay as scanned";
        assert out.rig().legs().get(3) == rig.legs().get(3) : "a level leg must stay as scanned";
        assert out.notes().get(2).contains("нет достижимой") : out.notes();
        assert StandPose.tilted(rig) && StandPose.tilted(out.rig()) : "a tilted sole was not reported";
        assert !StandPose.tilted(new Rig(List.of(out.rig().legs().get(0), out.rig().legs().get(1), out.rig().legs().get(3)), rig.bodySize())) : "aligned legs reported as tilted";
        GaitEngine.of(out.rig(), p, 1, true);
        List<String> again = StandPose.align(out.rig()).notes();
        assert again.size() == 1 && again.get(0).contains("нет достижимой") : "a second pass touched aligned legs: " + again;
        out.notes().forEach(System.out::println);
    }
}
