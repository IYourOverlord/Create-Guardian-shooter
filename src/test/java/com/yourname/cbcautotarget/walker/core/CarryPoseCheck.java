package com.yourname.cbcautotarget.walker.core;

import com.yourname.cbcautotarget.walker.model.JointSpec;
import com.yourname.cbcautotarget.walker.model.LegSlot;
import com.yourname.cbcautotarget.walker.model.LegSpec;
import com.yourname.cbcautotarget.walker.model.Rig;
import com.yourname.cbcautotarget.walker.model.Side;
import java.util.ArrayList;
import java.util.List;
import org.joml.Quaterniond;
import org.joml.Vector3d;

public class CarryPoseCheck {
    public static void main(String[] args) {
        var hull = new CarryPose.Pose(new Vector3d(3, 70, -5), new Quaterniond().rotationXYZ(0.2, 1.1, -0.3));
        var body = new CarryPose.Pose(new Vector3d(6, 68, -4), new Quaterniond().rotationXYZ(-0.7, 0.4, 0.9));
        var back = CarryPose.absolute(hull, CarryPose.relative(hull, body));
        assert back.pos().distance(body.pos()) < 1e-9;
        assert Math.abs(back.rot().dot(body.rot())) > 1 - 1e-9;

        Vector3d anchor = new Vector3d(100, 5, 100), rp = new Vector3d(101, 5.5, 99);
        Vector3d origin = CarryPose.origin(body, rp, anchor);
        Vector3d mapped = body.rot().transform(new Vector3d(anchor).sub(rp)).add(origin);
        assert mapped.distance(body.pos()) < 1e-9;

        Vector3d forward = new Vector3d(0, 0, 1);
        var start = new CarryPose.Pose(new Vector3d(), new Quaterniond());
        var keys = CarryPose.path(forward, 20, 30, 3, 3, 2, 1, Math.PI / 6);
        var end = CarryPose.sample(start, forward, keys, keys.get(keys.size() - 1).time());
        Vector3d down = end.rot().transform(new Vector3d(0, -1, 0));
        Vector3d nose = end.rot().transform(new Vector3d(forward));
        assert down.distance(forward) < 1e-9 : down;
        assert nose.distance(new Vector3d(0, 1, 0)) < 1e-9 : nose;
        assert Math.abs(end.pos().z + 2 - 30) < 1e-9 : end.pos();
        assert end.pos().y - 3 >= -2 : end.pos();
        assert CarryPose.sample(start, forward, keys, 0).pos().length() < 1e-9;
        assert CarryPose.path(forward, 20, Double.NaN, 3, 3, 2, 1, 1).size() == 2;
        double radius = Math.hypot(3, 2), rise = keys.get(2).offset().y, near = keys.get(3).offset().z;
        assert 2 + rise >= radius && 30 - near >= radius : "clearance";

        for (double close : new double[]{3, 8, 15}) {
            var closeKeys = CarryPose.path(forward, 20, close, 3, 3, 2, 1, Math.PI / 6);
            for (var key : closeKeys) assert key.offset().z <= close - 2 + 1e-9 : "through the wall " + close;
            assert Math.abs(closeKeys.get(closeKeys.size() - 1).offset().z - (close - 2)) < 1e-9;
        }

        assert CarryPose.cardinal(new Vector3d(0.3, 0, -0.9)).equals(new Vector3d(0, 0, -1));
        assert CarryPose.cardinal(new Vector3d(-0.8, 0, 0.6)).equals(new Vector3d(-1, 0, 0));
        assert CarryPose.median(new double[]{5, 5, 6, 5}) == 5 : "one raised foot must not lift the hull";

        double full = Math.PI;
        double last = 3.0;
        for (int i = 1; i <= 100; i++) {
            double q = CarryPose.blend(3.0, -3.0, -full, full, i / 100.0);
            assert Math.abs(q - last) < 0.01 : "jump at 180";
            last = q;
        }
        assert Math.abs(last - (2 * Math.PI - 3.0)) < 1e-9;
        assert Math.abs(CarryPose.blend(2.0, -2.0, -2.4, 2.4, 0.5)) < 1e-9 : "limited joint must not cross the stop";
        assert CarryPose.blend(0, 3.0, -2.4, 2.4, 1) <= 2.4;

        V3[] axes = {new V3(0, 1, 0), new V3(1, 0, 0), new V3(1, 0, 0)};
        V3[] points = {new V3(1, 0, 1), new V3(1, -1, 1), new V3(1, 1, 3)};
        List<JointSpec> joints = new ArrayList<>();
        for (int j = 0; j < 3; j++) joints.add(new JointSpec(j + 1, axes[j], points[j], 0.3 * j, -Math.PI, Math.PI, 0));
        V3 tip = new V3(1, -2, 4);
        var kin = new LegKinematics(new LegSpec(new LegSlot(Side.LEFT, 1), points[0], joints, tip, List.of(1.0, 2.0, 2.0), new V3(0, 1, 0)));
        double[] q0 = {0.5, -0.2, 0.9}, q1 = {-0.4, 0.7, 0.1};
        double[] d0 = new double[3], d1 = new double[3];
        for (int j = 0; j < 3; j++) {
            d0[j] = q0[j] - 0.3 * j;
            d1[j] = q1[j] - 0.3 * j;
        }
        V3 a = kin.fk(q0).tip(), b = kin.fk(q1).tip();
        var foot = CarryPose.link(new CarryPose.Pose(new Vector3d(a.x(), a.y(), a.z()), new Quaterniond()), axes, points, d0, d1, 2);
        assert foot.pos().distance(b.x(), b.y(), b.z()) < 1e-9 : foot.pos() + " " + b;
        var hip = points[0];
        var saved = new Rig(List.of(new LegSpec(new LegSlot(Side.LEFT, 1), hip, joints, tip, List.of(1.0, 2.0, 2.0), new V3(0, 1, 0))), new V3(1, 1, 1));
        var posed = kin.fk(q1);
        List<JointSpec> seen = new ArrayList<>();
        for (int j = 0; j < 3; j++) seen.add(new JointSpec(j + 1, posed.axes()[j], posed.points()[j], q1[j], -Math.PI, Math.PI, 0));
        V3 otherFace = posed.tip().add(new V3(0.5, 0.5, 0));
        var scan = new Rig(List.of(new LegSpec(new LegSlot(Side.LEFT, 1), hip, seen, otherFace, List.of(1.0, 2.0, 2.0), new V3(0, 1, 0))), new V3(1, 1, 1));
        assert saved.fits(scan, 0.1) : "a twisted leg must keep the saved stance";
        seen.set(2, new JointSpec(3, posed.axes()[2], posed.points()[2].add(new V3(0, 0, 1)), q1[2], -Math.PI, Math.PI, 0));
        var rebuilt = new Rig(List.of(new LegSpec(new LegSlot(Side.LEFT, 1), hip, seen, otherFace, List.of(1.0, 2.0, 2.0), new V3(0, 1, 0))), new V3(1, 1, 1));
        assert !saved.fits(rebuilt, 0.1) : "a rebuilt leg must not";
        System.out.println("CarryPoseCheck ok");
    }
}
