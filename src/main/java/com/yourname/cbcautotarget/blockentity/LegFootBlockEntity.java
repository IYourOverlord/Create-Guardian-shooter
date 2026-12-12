package com.yourname.cbcautotarget.blockentity;

import com.mojang.logging.LogUtils;
import com.yourname.cbcautotarget.CBCAutoTargetConfig;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.block.BlockEntitySubLevelActor;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.physics.constraint.ConstraintJointAxis;
import dev.ryanhcode.sable.api.physics.constraint.GenericConstraintConfiguration;
import dev.ryanhcode.sable.api.physics.constraint.GenericConstraintHandle;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import com.yourname.cbcautotarget.walker.core.HullAssist;
import com.yourname.cbcautotarget.walker.core.V3;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;

public class LegFootBlockEntity extends BlockEntity implements BlockEntitySubLevelActor {
    // ponytail: uncalibrated swing damping and no angular limits; upgrade path is setLimit per axis and a config value
    private static final double DAMPING = 20;
    // ponytail: uncalibrated self-levelling cap (rad/s^2) and lease length (ticks); upgrade path is config values
    private static final double LEVEL = 20;
    private static final long LEASE = 25;

    private UUID parent;
    private BlockPos home = BlockPos.ZERO;
    private Direction toParent = Direction.UP;
    private GenericConstraintHandle joint;
    private SubLevel parentSub;
    private long holdUntil;
    private boolean busy, failed;

    public LegFootBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public UUID parent() {
        return parent;
    }

    public BlockPos home() {
        return home;
    }

    public Direction toParent() {
        return toParent;
    }

    public void hold(long now) {
        holdUntil = now + LEASE;
    }

    public boolean linked() {
        return joint != null && joint.isValid();
    }

    @Override
    public void sable$tick(ServerSubLevel self) {
        if (!(level instanceof ServerLevel sl) || failed || busy) return;
        long now = sl.getGameTime();
        if (parent != null && holdUntil == 0) holdUntil = now + LEASE;
        boolean held = now < holdUntil;
        if (parent == null) {
            if (held) detach(sl, self);
        } else if (!held) attach(sl, self);
        else if (!linked()) link(sl, self);
        else if (CBCAutoTargetConfig.WALKER_DEBUG.get() && now % 20 == 0) report(self);
    }

    @Override
    public void sable$physicsTick(ServerSubLevel self, RigidBodyHandle handle, double dt) {
        if (!linked() || !handle.isValid()) return;
        Vector3d a = self.logicalPose().orientation().transform(new Vector3d(toParent.getStepX(), toParent.getStepY(), toParent.getStepZ()));
        Vector3d w = handle.getAngularVelocity(new Vector3d());
        V3 d = HullAssist.spin(new V3(a.x, a.y, a.z), new V3(w.x, w.y, w.z), LEVEL, Math.PI, dt);
        if (d.len() > 0) handle.addLinearAndAngularVelocity(new Vector3d(), new Vector3d(d.x(), d.y(), d.z()));
    }

    private void report(ServerSubLevel self) {
        Vector3d a = self.logicalPose().orientation().transform(new Vector3d(toParent.getStepX(), toParent.getStepY(), toParent.getStepZ()));
        Vector3d b = parentSub.logicalPose().orientation().transform(new Vector3d(toParent.getStepX(), toParent.getStepY(), toParent.getStepZ()));
        LogUtils.getLogger().info("[walker] foot {} toParent={} lean={} bend={}", worldPosition, toParent,
                Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, a.y)))), Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, a.dot(b))))));
    }

    private void detach(ServerLevel sl, ServerSubLevel self) {
        Direction d = null;
        for (Direction c : Direction.values())
            if (!sl.getBlockState(worldPosition.relative(c)).isAir()) {
                d = c;
                break;
            }
        if (d == null) return;
        busy = true;
        BlockPos pos = worldPosition;
        parent = self.getUniqueId();
        home = pos;
        toParent = d;
        setChanged();
        sl.getServer().execute(() -> {
            try {
                if (!isRemoved()) SubLevelAssemblyHelper.assembleBlocks(sl, pos, List.of(pos), new BoundingBox3i(pos.getX(), pos.getY(), pos.getZ(), pos.getX(), pos.getY(), pos.getZ()));
            } catch (RuntimeException e) {
                failed = true;
                LogUtils.getLogger().error("[walker] foot detach failed at {}", pos, e);
            }
        });
    }

    private void attach(ServerLevel sl, ServerSubLevel self) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(sl);
        if (container == null || !(container.getSubLevel(parent) instanceof ServerSubLevel ps) || ps.isRemoved()) return;
        if (!sl.getBlockState(home).isAir()) {
            failed = true;
            LogUtils.getLogger().error("[walker] foot reattach blocked at {} by {}", home, sl.getBlockState(home));
            return;
        }
        BlockPos from = worldPosition, to = home;
        parent = null;
        parentSub = null;
        busy = true;
        sl.getServer().execute(() -> {
            try {
                if (joint != null && joint.isValid()) joint.remove();
                joint = null;
                if (!isRemoved()) SubLevelAssemblyHelper.moveBlocks(sl, new SubLevelAssemblyHelper.AssemblyTransform(from, to, 0, Rotation.NONE, sl), List.of(from));
                if (container.getSubLevel(self.getUniqueId()) != null) container.removeSubLevel(self, SubLevelRemovalReason.REMOVED);
            } catch (RuntimeException e) {
                failed = true;
                LogUtils.getLogger().error("[walker] foot reattach failed at {}", from, e);
            }
        });
    }

    private void link(ServerLevel sl, ServerSubLevel self) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(sl);
        SubLevel p = container == null ? null : container.getSubLevel(parent);
        if (!(p instanceof ServerSubLevel ps) || ps.isRemoved()) return;
        try {
            joint = SubLevelPhysicsSystem.get(sl).getPipeline().addConstraint(ps, self,
                    new GenericConstraintConfiguration(face(home), face(worldPosition), new Quaterniond(), new Quaterniond(),
                            EnumSet.of(ConstraintJointAxis.LINEAR_X, ConstraintJointAxis.LINEAR_Y, ConstraintJointAxis.LINEAR_Z)));
            if (joint == null) return;
            joint.setContactsEnabled(false);
            for (ConstraintJointAxis a : ConstraintJointAxis.ANGULAR) joint.setMotor(a, 0, 0, DAMPING, false, 0);
            parentSub = p;
            LogUtils.getLogger().info("[walker] foot linked {} home={} toParent={}", worldPosition, home, toParent);
        } catch (RuntimeException e) {
            failed = true;
            LogUtils.getLogger().error("[walker] foot joint failed at {}", worldPosition, e);
        }
    }

    private Vector3d face(BlockPos at) {
        Vec3 c = at.getCenter();
        return new Vector3d(c.x + toParent.getStepX() * 0.5, c.y + toParent.getStepY() * 0.5, c.z + toParent.getStepZ() * 0.5);
    }

    @Override
    public Iterable<SubLevel> sable$getConnectionDependencies() {
        return parentSub == null ? null : List.of(parentSub);
    }

    @Override
    public void setRemoved() {
        if (joint != null && joint.isValid()) joint.remove();
        joint = null;
        super.setRemoved();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (parent == null) return;
        tag.putUUID("Parent", parent);
        tag.putLong("Home", home.asLong());
        tag.putInt("ToParent", toParent.get3DDataValue());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        parent = tag.hasUUID("Parent") ? tag.getUUID("Parent") : null;
        home = BlockPos.of(tag.getLong("Home"));
        toParent = Direction.from3DDataValue(tag.getInt("ToParent"));
    }
}
