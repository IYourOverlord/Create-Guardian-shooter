package com.yourname.cbcautotarget.blockentity;

import com.mojang.logging.LogUtils;
import com.yourname.cbcautotarget.CBCAutoTargetConfig;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.block.BlockEntitySubLevelActor;
import dev.ryanhcode.sable.api.physics.constraint.ConstraintJointAxis;
import dev.ryanhcode.sable.api.physics.constraint.GenericConstraintConfiguration;
import dev.ryanhcode.sable.api.physics.constraint.GenericConstraintHandle;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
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
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;

public class LegFootBlockEntity extends BlockEntity implements BlockEntitySubLevelActor {
    // ponytail: uncalibrated swing damping and no angular limits; upgrade path is setLimit per axis and a config value
    private static final double DAMPING = 20;

    private UUID parent;
    private BlockPos home = BlockPos.ZERO;
    private Direction toParent = Direction.UP;
    private GenericConstraintHandle joint;
    private SubLevel parentSub;
    private boolean detaching, failed;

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

    @Override
    public void sable$tick(ServerSubLevel self) {
        if (!(level instanceof ServerLevel sl) || failed) return;
        if (parent == null) detach(sl, self);
        else if (joint == null || !joint.isValid()) link(sl, self);
        else if (CBCAutoTargetConfig.WALKER_DEBUG.get() && sl.getGameTime() % 20 == 0) report(self);
    }

    private void report(ServerSubLevel self) {
        Vector3d up = self.logicalPose().orientation().transform(new Vector3d(0, 1, 0));
        Vector3d a = self.logicalPose().orientation().transform(new Vector3d(toParent.getStepX(), toParent.getStepY(), toParent.getStepZ()));
        Vector3d b = parentSub.logicalPose().orientation().transform(new Vector3d(toParent.getStepX(), toParent.getStepY(), toParent.getStepZ()));
        LogUtils.getLogger().info("[walker] foot {} toParent={} tilt={} bend={}", worldPosition, toParent,
                Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, up.y)))), Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, a.dot(b))))));
    }

    private void detach(ServerLevel sl, ServerSubLevel self) {
        if (detaching) return;
        Direction d = null;
        for (Direction c : Direction.values())
            if (!sl.getBlockState(worldPosition.relative(c)).isAir()) {
                d = c;
                break;
            }
        if (d == null) return;
        detaching = true;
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
