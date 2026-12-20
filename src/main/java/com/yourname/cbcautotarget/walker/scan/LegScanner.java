package com.yourname.cbcautotarget.walker.scan;

import com.verr1.synaxis.content.blocks.motor.AbstractCompanionJointedBlockEntity;
import com.verr1.synaxis.content.blocks.motor.AbstractDynamicMotorBlockEntity;
import com.verr1.synaxis.foundation.physics.BodyId;
import com.verr1.synaxis.foundation.physics.PhysicsBodyView;
import com.verr1.synaxis.foundation.physics.SynaxisPhysics;
import com.yourname.cbcautotarget.compat.SableCompat;
import com.yourname.cbcautotarget.walker.core.V3;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.primitives.AABBic;

public final class LegScanner {
    private static final V3 ZERO = new V3(0, 0, 0);

    public record Result(RigBuilder.Output output, boolean complete) {}

    private record Frame(Vector3d origin, Vector3d fwd, Vector3d up, Vector3d right) {
        V3 rig(Vector3dc w) {
            double x = w.x() - origin.x, y = w.y() - origin.y, z = w.z() - origin.z;
            return new V3(x * fwd.x + y * fwd.y + z * fwd.z, x * up.x + y * up.y + z * up.z, x * right.x + y * right.y + z * right.z);
        }
    }

    private LegScanner() {}

    public static Optional<Result> scan(ServerLevel level, BlockPos soulPos, Direction facing) {
        Optional<BodyId> hullId = SynaxisPhysics.bodyAt(level, soulPos);
        Optional<PhysicsBodyView> hullView = hullId.flatMap(id -> SynaxisPhysics.runtime().read(id));
        if (hullView.isEmpty()) return Optional.empty();
        Frame frame = frameOf(hullView.get(), soulPos, facing);

        boolean complete = true;
        Set<BodyId> bodyIds = new LinkedHashSet<>(List.of(hullId.get()));
        List<RigBuilder.JointRec> joints = new ArrayList<>();
        for (BlockPos p : SableCompat.synaxisBlocks(level, soulPos)) {
            BlockEntity be = SableCompat.findBlockEntityInSubLevels(level, p);
            if (!(be instanceof AbstractCompanionJointedBlockEntity j)) continue;
            Optional<BodyId> owner = j.physicsBodyId();
            if (owner.isEmpty()) {
                complete = false;
                continue;
            }
            Optional<BodyId> companion = j.resolveCompanionBodyId();
            if (companion.isEmpty() && j.hasConnectionIntent()) complete = false;
            bodyIds.add(owner.get());
            companion.ifPresent(bodyIds::add);
            String id = owner.get().id() + ":" + p.getX() + "," + p.getY() + "," + p.getZ();
            String comp = companion.map(c -> c.id().toString()).orElse(null);
            if (j instanceof AbstractDynamicMotorBlockEntity m) {
                PhysicsBodyView v = m.readSelfPhysics();
                if (v.isEmpty()) complete = false;
                Vec3 c = m.getBlockPos().relative(m.getDirection()).getCenter();
                Vector3d anchor = new Vector3d(c.x + m.selfOffsetX(), c.y + m.selfOffsetY(), c.z + m.selfOffsetZ());
                Direction d = m.renderAxis();
                Vector3d base = v.modelToWorldPosition(anchor);
                Vector3d tip = v.modelToWorldPosition(new Vector3d(anchor).add(d.getStepX() * 0.25, d.getStepY() * 0.25, d.getStepZ() * 0.25));
                Vector3d axis = tip.sub(base, new Vector3d()).normalize();
                joints.add(new RigBuilder.JointRec(id, m.deviceName(), owner.get().id().toString(), comp, true,
                        frame.rig(base), new V3(axis.dot(frame.fwd), axis.dot(frame.up), axis.dot(frame.right)), m.currentAngle()));
            } else {
                joints.add(new RigBuilder.JointRec(id, j.deviceName(), owner.get().id().toString(), comp, false, ZERO, ZERO, 0));
            }
        }

        java.util.Map<BodyId, List<V3>> feet = new java.util.HashMap<>(), soles = new java.util.HashMap<>();
        for (BlockPos p : SableCompat.footBlocks(level, soulPos)) {
            Optional<BodyId> id = SynaxisPhysics.bodyAt(level, p);
            Optional<PhysicsBodyView> v = id.flatMap(i -> SynaxisPhysics.runtime().read(i));
            if (v.isEmpty()) {
                complete = false;
                continue;
            }
            Sole sole = soleOf(v.get(), p, frame);
            feet.computeIfAbsent(id.get(), k -> new ArrayList<>()).add(sole.point());
            soles.computeIfAbsent(id.get(), k -> new ArrayList<>()).add(sole.normal());
            bodyIds.add(id.get());
        }

        List<RigBuilder.BodyRec> bodies = new ArrayList<>();
        for (BodyId id : bodyIds) {
            Optional<PhysicsBodyView> v = SynaxisPhysics.runtime().read(id);
            if (v.isEmpty()) {
                complete = false;
                continue;
            }
            bodies.add(new RigBuilder.BodyRec(id.id().toString(), feet.getOrDefault(id, List.of()), soles.getOrDefault(id, List.of())));
        }
        RigBuilder.Input in = new RigBuilder.Input(hullId.get().id().toString(), size(hullView.get(), frame), joints, bodies);
        return Optional.of(new Result(RigBuilder.build(in), complete));
    }

    private static Frame frameOf(PhysicsBodyView hull, BlockPos soulPos, Direction facing) {
        Vec3 c = soulPos.getCenter();
        Vector3d origin = hull.modelToWorldPosition(new Vector3d(c.x, c.y, c.z));
        Vector3d fwd = hull.modelToWorldPosition(new Vector3d(c.x + facing.getStepX(), c.y, c.z + facing.getStepZ())).sub(origin).normalize();
        Vector3d up = hull.modelToWorldPosition(new Vector3d(c.x, c.y + 1, c.z)).sub(origin);
        up.sub(fwd.mul(up.dot(fwd), new Vector3d())).normalize();
        return new Frame(origin, fwd, up, fwd.cross(up, new Vector3d()));
    }

    private static List<V3> corners(PhysicsBodyView view, Frame frame) {
        AABBic b = view.modelAABBi();
        List<V3> pts = new ArrayList<>();
        // ponytail: assumes the model AABB max is an inclusive block index; if it is exclusive the foot tip is one block too low, check against the in-game report
        for (int x : new int[]{b.minX(), b.maxX() + 1})
            for (int y : new int[]{b.minY(), b.maxY() + 1})
                for (int z : new int[]{b.minZ(), b.maxZ() + 1})
                    pts.add(frame.rig(view.modelToWorldPosition(new Vector3d(x, y, z))));
        return pts;
    }

    private record Sole(V3 point, V3 normal) {}

    private static Sole soleOf(PhysicsBodyView view, BlockPos p, Frame frame) {
        Vec3 c = p.getCenter();
        V3 mid = frame.rig(view.modelToWorldPosition(new Vector3d(c.x, c.y, c.z))), low = null;
        for (Direction d : Direction.values()) {
            V3 q = frame.rig(view.modelToWorldPosition(new Vector3d(c.x + d.getStepX() * 0.5, c.y + d.getStepY() * 0.5, c.z + d.getStepZ() * 0.5)));
            if (low == null || q.y() < low.y()) low = q;
        }
        return new Sole(low, mid.sub(low).unit());
    }

    private static V3 size(PhysicsBodyView view, Frame frame) {
        List<V3> pts = corners(view, frame);
        return new V3(span(pts.stream().mapToDouble(V3::x).toArray()), span(pts.stream().mapToDouble(V3::y).toArray()), span(pts.stream().mapToDouble(V3::z).toArray()));
    }

    private static double span(double[] v) {
        return java.util.Arrays.stream(v).max().orElse(0) - java.util.Arrays.stream(v).min().orElse(0);
    }
}
