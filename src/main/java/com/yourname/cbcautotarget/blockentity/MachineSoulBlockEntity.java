package com.yourname.cbcautotarget.blockentity;

import com.simibubi.create.Create;
import com.simibubi.create.content.redstone.link.IRedstoneLinkable;
import com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler.Frequency;
import com.yourname.cbcautotarget.block.MachineSoulBlock;
import com.yourname.cbcautotarget.ModBlocks;
import com.yourname.cbcautotarget.compat.SableCompat;
import com.yourname.cbcautotarget.event.HiddenSynaxisSync;
import com.yourname.cbcautotarget.filter.CommanderFilterData;
import com.yourname.cbcautotarget.filter.TargetCategory;
import com.yourname.cbcautotarget.filter.TargetFilterData;
import com.yourname.cbcautotarget.filter.WhitelistMode;
import com.yourname.cbcautotarget.menu.MachineSoulMenu;
import com.yourname.cbcautotarget.network.SyncMachineSoulStatusPacket;
import com.yourname.cbcautotarget.signal.SoulDirectSignals;
import com.yourname.cbcautotarget.util.HeadingPicker;
import com.yourname.cbcautotarget.util.PathPlanner;
import dev.ryanhcode.sable.api.block.BlockEntitySubLevelActor;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.physics.mass.MassData;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.createmod.catnip.data.Couple;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.function.DoubleUnaryOperator;

import javax.annotation.Nullable;

public class MachineSoulBlockEntity extends BlockEntity implements MenuProvider, BlockEntitySubLevelActor {

    private static final Logger LOGGER = LoggerFactory.getLogger(MachineSoulBlockEntity.class);

    public enum CommandRole {
        MOVE_FORWARD,
        MOVE_BACKWARD,
        MOVE_LEFT,
        MOVE_RIGHT,
        MOVE_UP,
        MOVE_DOWN,
        FIRE;

        public String nbtKey() { return name(); }

        public Tab tab() {
            return switch (this) {
                case MOVE_FORWARD, MOVE_BACKWARD, MOVE_LEFT, MOVE_RIGHT,
                     MOVE_UP, MOVE_DOWN -> Tab.MOVEMENT;
                case FIRE -> Tab.ACTION;
            };
        }
    }

    public enum Tab { VISION, MOVEMENT, ACTION, TARGET, NPC }

    public static class CommandSlot {
        public final CommandRole role;
        public ItemStack freq0;
        public ItemStack freq1;

        public CommandSlot(CommandRole role) {
            this.role  = role;
            this.freq0 = ItemStack.EMPTY;
            this.freq1 = ItemStack.EMPTY;
        }

        @Nullable
        public Couple<Frequency> toFrequency() {
            if (freq0.isEmpty() && freq1.isEmpty()) return null;
            return Couple.create(Frequency.of(freq0), Frequency.of(freq1));
        }

        public boolean isAssigned() {
            return !freq0.isEmpty() || !freq1.isEmpty();
        }

        public CompoundTag save(HolderLookup.Provider registries) {
            CompoundTag tag = new CompoundTag();
            tag.putString("Role", role.name());
            tag.put("Freq0", freq0.saveOptional(registries));
            tag.put("Freq1", freq1.saveOptional(registries));
            return tag;
        }

        public static CommandSlot load(CompoundTag tag, HolderLookup.Provider registries) {
            CommandRole role = CommandRole.valueOf(tag.getString("Role"));
            CommandSlot slot = new CommandSlot(role);
            slot.freq0 = ItemStack.parseOptional(registries, tag.getCompound("Freq0"));
            slot.freq1 = ItemStack.parseOptional(registries, tag.getCompound("Freq1"));
            return slot;
        }
    }

    private static final int    SCAN_INTERVAL           = 10;
    public  static final int    DEFAULT_DETECTION_RADIUS = 30;
    public  static final int    MIN_DETECTION_RADIUS     = 5;
    public  static final int    MAX_DETECTION_RADIUS     = 128;
    private static final double STEP_HEIGHT     = 1.0;
    private static final double PATH_LOOKAHEAD  = 6.0;
    private static final double PATH_MARGIN     = 1.5;
    private static final long   EXTENT_INTERVAL = 100;
    private static final double CELL            = 2.0;
    private static final double PLAN_RANGE      = 48.0;
    private static final int    PLAN_MAX_EXPAND = 600;
    private static final long   PLAN_INTERVAL   = 40;
    private static final double PLAN_GOAL_SHIFT = 6.0;
    private static final double WP_REACH        = 1.5;
    private static final double TURN_DEADBAND_BLOCKED_DEG = 5.0;
    private static final double ALIGN_MARGIN    = 6.0;
    private static final double TURN_WEIGHT     = 2.0;
    public  static final int    DEFAULT_KEEP_DISTANCE    = 0;
    public  static final int    MIN_KEEP_DISTANCE        = 0;
    public  static final int    MAX_KEEP_DISTANCE        = 64;

    public  static final int    DEFAULT_STAND_STILL_DISTANCE = 0;
    public  static final int    MIN_STAND_STILL_DISTANCE     = 0;
    public  static final int    MAX_STAND_STILL_DISTANCE     = 64;
    private static final int    LINK_SEARCH_RADIUS       = 128;
    private static final int    SUBLEVEL_CACHE_INTERVAL  = 40;

    public  static final int    MIN_FOV_DEG = 1;
    public  static final int    MAX_FOV_DEG = 90;
    public  static final int    DEFAULT_STOP_FOV_DEG   = 25;
    public  static final int    DEFAULT_ATTACK_FOV_DEG = 90;

    private final Map<CommandRole, CommandSlot>  slots         = new EnumMap<>(CommandRole.class);
    private final Map<CommandRole, ActiveSignal> activeSignals = new EnumMap<>(CommandRole.class);

    public record DirectTarget(BlockPos offset, Direction face) { }

    private final Map<CommandRole, List<DirectTarget>> directTargets = new EnumMap<>(CommandRole.class);

    private final Set<UUID> viewingPlayers = new HashSet<>();

    private int detectionRadius = DEFAULT_DETECTION_RADIUS;

    private int keepDistance = DEFAULT_KEEP_DISTANCE;

    private int standStillDistance = DEFAULT_STAND_STILL_DISTANCE;

    private int stopFov   = DEFAULT_STOP_FOV_DEG;
    private int attackFov = DEFAULT_ATTACK_FOV_DEG;

    private boolean targetSearchActive = true;

    private boolean requireSubLevel = false;

    private boolean gyroStabilizationActive = false;

    private boolean creativeLocked = false;

    private boolean destroySynaxis = false;

    private boolean destroyStructure = false;

    private final Vector3d gyroPrevAngularVelocityLocal = new Vector3d();
    private final Vector3d gyroLastAppliedImpulseLocal = new Vector3d();
    private final Vector3d gyroFilteredDisturbanceLocal = new Vector3d();
    private boolean gyroHasObservedTick = false;
    private long gyroLastLogMs = 0L;

    private static final double GYRO_EPS = 1e-6;
    private static final double GYRO_OMEGA_TARGET = 2.0;
    private static final double GYRO_ENGAGE_TILT  = Math.toRadians(35.0);
    private static final double GYRO_RELEASE_TILT = Math.toRadians(12.0);
    private static final double GYRO_MAX_ERROR_ANGLE = Math.toRadians(90.0);
    private boolean gyroEngaged = false;
    private static final double GYRO_ROLL_DAMPING = 1.0;
    private static final double GYRO_DAMPING_RATIO = 1.0;
    private static final double GYRO_FEED_FORWARD_SMOOTHING = 0.15;
    private static final double GYRO_FEED_FORWARD_GAIN = 0.0;
    private static final double GYRO_DISTURBANCE_DELTA_OMEGA_CAP = 1.0;
    private static final double GYRO_YAW_DAMPING = 0.5;

    private boolean targetPlayers = true;

    private final TargetFilterData playerFilterData = new TargetFilterData();

    private WhitelistMode whitelistMode = WhitelistMode.TARGET;

    private final CommanderFilterData commanderFilterData = new CommanderFilterData();

    private int scanCounter     = 0;
    private int guiCheckCounter = 0;

    private boolean triggerSentThisCycle  = false;
    private boolean wasInSubLevelLastTick = false;

    @Nullable private ServerSubLevel cachedSubLevel = null;
    @Nullable private SableCompat.Extent extent = null;
    private long extentTime = Long.MIN_VALUE / 2;
    private int  dodgeSign  = 1;
    private List<Vec3> path = List.of();
    private Vec3 pathGoal = Vec3.ZERO;
    private long pathTime = Long.MIN_VALUE / 2;
    private int subLevelCacheTimer                  = 0;

    public MachineSoulBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        for (CommandRole role : CommandRole.values()) {
            slots.put(role, new CommandSlot(role));
        }
    }

    public CommandSlot getSlot(CommandRole role) { return slots.get(role); }

    public int getDetectionRadius() { return detectionRadius; }

    public void setDetectionRadius(int radius) {
        this.detectionRadius = Math.max(MIN_DETECTION_RADIUS,
                Math.min(MAX_DETECTION_RADIUS, radius));
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    public int getKeepDistance() { return keepDistance; }

    public void setKeepDistance(int distance) {
        this.keepDistance = Math.max(MIN_KEEP_DISTANCE,
                Math.min(MAX_KEEP_DISTANCE, distance));
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    public int getStopFov()   { return stopFov; }
    public int getAttackFov() { return attackFov; }

    public void setFov(int stop, int attack) {
        this.stopFov   = Math.max(MIN_FOV_DEG, Math.min(MAX_FOV_DEG, stop));
        this.attackFov = Math.max(MIN_FOV_DEG, Math.min(MAX_FOV_DEG, attack));
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    public int getStandStillDistance() { return standStillDistance; }

    public void setStandStillDistance(int distance) {
        this.standStillDistance = Math.max(MIN_STAND_STILL_DISTANCE,
                Math.min(MAX_STAND_STILL_DISTANCE, distance));
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    public void assignSlot(CommandRole role, ItemStack freq0, ItemStack freq1) {
        CommandSlot slot = slots.get(role);
        slot.freq0 = freq0.copy();
        slot.freq1 = freq1.copy();
        deactivateSignal(role);
        setChanged();
        LOGGER.info("[MachineSoul] assignSlot pos={} role={} freq0={} freq1={} | levelClass={}",
                worldPosition, role,
                freq0.isEmpty() ? "EMPTY" : freq0.getItem().toString(),
                freq1.isEmpty() ? "EMPTY" : freq1.getItem().toString(),
                level != null ? level.getClass().getSimpleName() : "null");
        if (level != null && !level.isClientSide) {
            LOGGER.info("[MachineSoul] assignSlot sendBlockUpdated → pos={}", worldPosition);
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        } else {
            LOGGER.warn("[MachineSoul] assignSlot: sendBlockUpdated SKIPPED pos={} level={} isClient={}",
                    worldPosition,
                    level == null ? "null" : level.getClass().getSimpleName(),
                    level != null && level.isClientSide);
        }
    }

    public boolean toggleDirectTarget(CommandRole role, BlockPos targetPos, Direction face) {
        DirectTarget target = new DirectTarget(targetPos.subtract(worldPosition), face);
        List<DirectTarget> list = directTargets.computeIfAbsent(role, r -> new ArrayList<>());
        boolean added = !list.remove(target);
        if (added) list.add(target);
        if (list.isEmpty()) directTargets.remove(role);
        deactivateSignal(role);
        syncBindings();
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
        return added;
    }

    public int removeDirectTargetsAt(BlockPos targetPos, Direction face) {
        DirectTarget target = new DirectTarget(targetPos.subtract(worldPosition), face);
        int removed = 0;
        Iterator<Map.Entry<CommandRole, List<DirectTarget>>> it = directTargets.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<CommandRole, List<DirectTarget>> entry = it.next();
            if (!entry.getValue().remove(target)) continue;
            removed++;
            deactivateSignal(entry.getKey());
            if (entry.getValue().isEmpty()) it.remove();
        }
        if (removed > 0) {
            syncBindings();
            setChanged();
            if (level != null && !level.isClientSide) {
                level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
            }
        }
        return removed;
    }

    private void syncBindings() {
        if (level == null || level.isClientSide) return;
        Set<SoulDirectSignals.Face> faces = new HashSet<>();
        for (List<DirectTarget> list : directTargets.values()) {
            for (DirectTarget t : list) {
                faces.add(SoulDirectSignals.Face.of(worldPosition.offset(t.offset()), t.face()));
            }
        }
        SoulDirectSignals.setBindings(level, worldPosition, faces);
    }

    public void clearSlot(CommandRole role) {
        CommandSlot slot = slots.get(role);
        slot.freq0 = ItemStack.EMPTY;
        slot.freq1 = ItemStack.EMPTY;
        deactivateSignal(role);
        setChanged();
        LOGGER.info("[MachineSoul] clearSlot pos={} role={}", worldPosition, role);
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    public boolean isTargetSearchActive() { return targetSearchActive; }

    private boolean redstoneWasPowered = false;

    public void setTargetSearchActive(boolean active) {
        this.targetSearchActive = active;
        if (!active) deactivateAll();
        setChanged();
        LOGGER.info("[MachineSoul] setTargetSearchActive pos={} -> {}", worldPosition, active);
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    public boolean isGyroStabilizationActive() { return gyroStabilizationActive; }

    public void setGyroStabilizationActive(boolean active) {
        this.gyroStabilizationActive = active;
        setChanged();
        LOGGER.info("[MachineSoul] setGyroStabilizationActive pos={} -> {}", worldPosition, active);
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    public boolean isDestroyStructure() { return destroyStructure; }

    public void setDestroyStructure(boolean on) {
        this.destroyStructure = on;
        setChanged();
    }

    public boolean isDestroySynaxis() { return destroySynaxis; }

    public void setDestroySynaxis(boolean on) {
        this.destroySynaxis = on;
        setChanged();
    }

    public boolean isCreativeLocked() { return creativeLocked; }

    public void setCreativeLocked(boolean locked) {
        this.creativeLocked = locked;
        setChanged();
        LOGGER.info("[MachineSoul] setCreativeLocked pos={} -> {}", worldPosition, locked);
        if (level instanceof ServerLevel sl) HiddenSynaxisSync.set(sl, worldPosition, locked);
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    public boolean isRequireSubLevel() { return requireSubLevel; }

    public void setRequireSubLevel(boolean require) {
        this.requireSubLevel = require;
        setChanged();
        LOGGER.info("[MachineSoul] setRequireSubLevel pos={} -> {}", worldPosition, require);
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    public boolean isTargetPlayers() { return targetPlayers; }

    public void setTargetPlayers(boolean enabled) {
        this.targetPlayers = enabled;
        if (!enabled) deactivateAll();
        setChanged();
        LOGGER.info("[MachineSoul] setTargetPlayers pos={} -> {}", worldPosition, enabled);
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    public TargetFilterData getPlayerFilterData() { return playerFilterData; }

    public WhitelistMode getWhitelistMode() { return whitelistMode; }
    public void setWhitelistMode(WhitelistMode mode) { this.whitelistMode = mode; }

    public CommanderFilterData getCommanderFilterData() { return commanderFilterData; }

    public void onPlayerOpened(ServerPlayer player) { viewingPlayers.add(player.getUUID()); }
    public void onPlayerSaved(ServerPlayer player)  { viewingPlayers.remove(player.getUUID()); }
    public void onMenuClosed(Player player)          { viewingPlayers.remove(player.getUUID()); }

    @Override
    public Component getDisplayName() {
        return Component.translatable("gui.cbc_autotarget.soul.title");
    }

    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return new MachineSoulMenu(containerId, playerInventory, this);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state,
                                  MachineSoulBlockEntity be) {
        if (level.isClientSide) return;
        if (!(level instanceof ServerLevel sl)) return;

        if (SableCompat.isAvailable()) {
            if (++be.subLevelCacheTimer >= SUBLEVEL_CACHE_INTERVAL) {
                be.subLevelCacheTimer = 0;
                be.cachedSubLevel = SableCompat.getSubLevelForBlock(sl, pos);
            }
            if (be.cachedSubLevel == null && be.subLevelCacheTimer == 0) {
                be.cachedSubLevel = SableCompat.getSubLevelForBlock(sl, pos);
            }
        }

        boolean powered = level.hasNeighborSignal(pos);
        if (!powered && be.redstoneWasPowered) {
            be.setRequireSubLevel(false);
            be.setTargetSearchActive(false);
        }
        be.redstoneWasPowered = powered;

        boolean operational = be.requireSubLevel
                ? (SableCompat.isAvailable() && be.cachedSubLevel != null)
                : (be.targetSearchActive || powered);
        if (!operational) {
            be.deactivateAll();
            return;
        }

        if (SableCompat.isAvailable()) {
            boolean inSubLevel = be.cachedSubLevel != null;
            if (inSubLevel && !be.wasInSubLevelLastTick) {
                if (!be.triggerSentThisCycle) {
                    be.triggerSentThisCycle  = true;
                    be.wasInSubLevelLastTick = true;
                    be.triggerNearestCommander(sl);
                }
            } else if (!inSubLevel && be.wasInSubLevelLastTick) {
                be.wasInSubLevelLastTick = false;
                be.triggerSentThisCycle  = false;
            } else {
                be.wasInSubLevelLastTick = inSubLevel;
            }
        }

        if (!be.viewingPlayers.isEmpty()) {
            if (++be.guiCheckCounter >= SCAN_INTERVAL) {
                be.guiCheckCounter = 0;
                be.doGuiLinkCheck(sl);
            }
        } else {
            be.guiCheckCounter = 0;
        }

        if (++be.scanCounter < SCAN_INTERVAL) return;
        be.scanCounter = 0;
        be.doScan(sl, pos, state);
    }

    private Vec3 getWorldCenter() {
        Vec3 local = Vec3.atCenterOf(worldPosition);
        if (cachedSubLevel != null) {
            return SableCompat.toWorldPos(cachedSubLevel, local);
        }
        return local;
    }

    private Vec3 getWorldFacingVector(Direction facing) {
        Vec3 local = Vec3.atLowerCornerOf(facing.getNormal());
        if (cachedSubLevel != null) {
            return SableCompat.toWorldVelocity(cachedSubLevel, local).normalize();
        }
        return local;
    }

    @Override
    public void sable$physicsTick(ServerSubLevel subLevel, RigidBodyHandle handle, double timeStep) {
        if (!gyroStabilizationActive) return;
        if (!handle.isValid()) return;

        MassData massData = subLevel.getMassTracker();
        if (massData == null || massData.isInvalid() || massData.getMass() <= GYRO_EPS) {
            gyroHasObservedTick = false;
            gyroFilteredDisturbanceLocal.zero();
            return;
        }

        BlockState state = getBlockState();
        Direction facing = state.hasProperty(MachineSoulBlock.FACING)
                ? state.getValue(MachineSoulBlock.FACING)
                : Direction.SOUTH;

        Vector3d localForward = new Vector3d(facing.getStepX(), facing.getStepY(), facing.getStepZ()).normalize();
        Vector3d localUpRef = Math.abs(localForward.y) > 0.999
                ? new Vector3d(0.0, 0.0, 1.0)
                : new Vector3d(0.0, 1.0, 0.0);
        Vector3d localUp = new Vector3d(localUpRef)
                .sub(new Vector3d(localForward).mul(localUpRef.dot(localForward)))
                .normalize();

        Quaterniond orientation = new Quaterniond(subLevel.logicalPose().orientation());
        Vector3d worldUp = new Vector3d(0.0, 1.0, 0.0);

        Matrix3d inverseInertia = new Matrix3d(massData.getInverseInertiaTensor());
        Matrix3d inertiaTensor = new Matrix3d(inverseInertia).invert();

        Vector3d angularVelocityWorld = handle.getAngularVelocity(new Vector3d());
        Vector3d angularVelocityLocal = orientation.transformInverse(new Vector3d(angularVelocityWorld));
        Vector3d worldUpLocal = orientation.transformInverse(new Vector3d(worldUp));

        double yawRate = angularVelocityLocal.dot(worldUpLocal);
        angularVelocityLocal.fma(-yawRate, worldUpLocal);

        Vector3d currentUpWorld = orientation.transform(new Vector3d(localUp)).normalize();
        Vector3d errorAxisWorld = new Vector3d(currentUpWorld).cross(worldUp);
        double sinTilt = errorAxisWorld.length();
        double tilt = Math.atan2(sinTilt, currentUpWorld.dot(worldUp));

        if (sinTilt > GYRO_EPS) {
            errorAxisWorld.div(sinTilt);
        } else {
            errorAxisWorld.set(orientation.transform(new Vector3d(1.0, 0.0, 0.0)));
            errorAxisWorld.y = 0.0;
            if (errorAxisWorld.lengthSquared() < GYRO_EPS) errorAxisWorld.set(1.0, 0.0, 0.0);
            errorAxisWorld.normalize();
        }
        errorAxisWorld.mul(Math.min(tilt, GYRO_MAX_ERROR_ANGLE));
        Vector3d errorAxisLocal = orientation.transformInverse(new Vector3d(errorAxisWorld));

        gyroEngaged = tilt > (gyroEngaged ? GYRO_RELEASE_TILT : GYRO_ENGAGE_TILT);
        if (!gyroEngaged) {
            gyroHasObservedTick = false;
            gyroFilteredDisturbanceLocal.zero();
            Vector3d rollPitchImpulseLocal = new Vector3d();
            inertiaTensor.transform(angularVelocityLocal, rollPitchImpulseLocal).mul(-GYRO_ROLL_DAMPING);
            if (Double.isFinite(rollPitchImpulseLocal.x) && Double.isFinite(rollPitchImpulseLocal.y)
                    && Double.isFinite(rollPitchImpulseLocal.z)) {
                handle.applyAngularImpulse(orientation.transform(rollPitchImpulseLocal));
            }
            return;
        }

        Vector3d disturbanceImpulseLocal = new Vector3d();
        if (gyroHasObservedTick) {
            Vector3d disturbanceDeltaOmega = new Vector3d(angularVelocityLocal).sub(gyroPrevAngularVelocityLocal);
            Vector3d deltaOmegaLocal = new Vector3d();
            inverseInertia.transform(new Vector3d(gyroLastAppliedImpulseLocal), deltaOmegaLocal);
            deltaOmegaLocal.fma(-deltaOmegaLocal.dot(worldUpLocal), worldUpLocal);
            disturbanceDeltaOmega.sub(deltaOmegaLocal);
            double distMag = disturbanceDeltaOmega.length();
            if (distMag > GYRO_DISTURBANCE_DELTA_OMEGA_CAP && distMag > GYRO_EPS) {
                disturbanceDeltaOmega.mul(GYRO_DISTURBANCE_DELTA_OMEGA_CAP / distMag);
            }
            inertiaTensor.transform(disturbanceDeltaOmega, disturbanceImpulseLocal);
            disturbanceImpulseLocal.fma(-disturbanceImpulseLocal.dot(worldUpLocal), worldUpLocal);
        }
        gyroFilteredDisturbanceLocal.lerp(disturbanceImpulseLocal, GYRO_FEED_FORWARD_SMOOTHING);

        double inertia = (inertiaTensor.m00() + inertiaTensor.m11() + inertiaTensor.m22()) / 3.0;
        double ramp = Math.min(1.0, Math.max(0.0, (tilt - GYRO_RELEASE_TILT) / (GYRO_ENGAGE_TILT - GYRO_RELEASE_TILT)));
        double kp = GYRO_OMEGA_TARGET * GYRO_OMEGA_TARGET * inertia * ramp;
        double kd = 2.0 * GYRO_DAMPING_RATIO * GYRO_OMEGA_TARGET * inertia;

        Vector3d restoringImpulseLocal = new Vector3d(errorAxisLocal).mul(kp * timeStep);
        Vector3d dampingImpulseLocal = new Vector3d(angularVelocityLocal).mul(-kd * timeStep);
        restoringImpulseLocal.add(dampingImpulseLocal);
        restoringImpulseLocal.fma(-GYRO_FEED_FORWARD_GAIN, gyroFilteredDisturbanceLocal);

        restoringImpulseLocal.fma(-restoringImpulseLocal.dot(worldUpLocal), worldUpLocal);

        double yawDampFraction = Math.min(1.0, GYRO_YAW_DAMPING * timeStep);
        Vector3d yawDampingImpulseLocal = new Vector3d();
        inertiaTensor.transform(worldUpLocal, yawDampingImpulseLocal);
        yawDampingImpulseLocal.mul(-yawDampFraction * yawRate);
        restoringImpulseLocal.add(yawDampingImpulseLocal);

        if (!Double.isFinite(restoringImpulseLocal.x) || !Double.isFinite(restoringImpulseLocal.y) || !Double.isFinite(restoringImpulseLocal.z)) {
            gyroHasObservedTick = false;
            gyroFilteredDisturbanceLocal.zero();
            return;
        }

        Vector3d restoringImpulseWorld = orientation.transform(new Vector3d(restoringImpulseLocal));
        handle.applyAngularImpulse(restoringImpulseWorld);

        gyroPrevAngularVelocityLocal.set(angularVelocityLocal);
        gyroLastAppliedImpulseLocal.set(restoringImpulseLocal);
        gyroHasObservedTick = true;

        double tiltError = tilt;
        gyroDebugLog(() -> String.format(Locale.ROOT,
                "tilt=%.4f yawRate=%.4f inertia=%.3f kp=%.3f kd=%.3f impulse=(%.4f,%.4f,%.4f) disturbance=(%.4f,%.4f,%.4f)",
                tiltError, yawRate, inertia, kp, kd,
                restoringImpulseLocal.x, restoringImpulseLocal.y, restoringImpulseLocal.z,
                gyroFilteredDisturbanceLocal.x, gyroFilteredDisturbanceLocal.y, gyroFilteredDisturbanceLocal.z));
    }

    private void gyroDebugLog(java.util.function.Supplier<String> message) {
        long now = System.currentTimeMillis();
        if (now - gyroLastLogMs < 1000L) return;
        gyroLastLogMs = now;
        LOGGER.info("[MachineSoul][gyro] pos={} {}", worldPosition, message.get());
    }

    private ServerLevel getPlayerSearchLevel(ServerLevel sl) {
        if (!SableCompat.isAvailable() || cachedSubLevel == null) return sl;
        for (ServerLevel candidate : sl.getServer().getAllLevels()) {
            if (SubLevelContainer.getContainer(candidate) != null) return candidate;
        }
        return sl;
    }

    private void doScan(ServerLevel sl, BlockPos pos, BlockState state) {
        Direction facing = state.hasProperty(MachineSoulBlock.FACING)
                ? state.getValue(MachineSoulBlock.FACING)
                : Direction.SOUTH;

        Vec3 worldCenter = getWorldCenter();
        Vec3 worldFacing = getWorldFacingVector(facing);

        double facingYawDeg = Math.toDegrees(Math.atan2(-worldFacing.x, worldFacing.z));

        ServerLevel searchLevel = getPlayerSearchLevel(sl);
        double r = detectionRadius;
        AABB box = AABB.ofSize(worldCenter, r * 2, r * 2, r * 2);
        final boolean wlEnabled = targetPlayers && playerFilterData.isWhitelistEnabled();
        final Set<String> wl = playerFilterData.getWhitelist();

        List<ServerPlayer> allPlayers = !targetPlayers ? List.of()
                : searchLevel.getEntitiesOfClass(ServerPlayer.class, box,
                p -> !p.isSpectator() && !p.isCreative() && p.position().distanceTo(worldCenter) <= r);

        List<ServerPlayer> inList  = new ArrayList<>();
        List<ServerPlayer> outList = new ArrayList<>();
        for (ServerPlayer p : allPlayers) {
            if (wlEnabled && wl.contains(p.getName().getString())) inList.add(p);
            else outList.add(p);
        }

        List<ServerPlayer> players;
        boolean followMode;

        if (!wlEnabled) {
            players    = allPlayers;
            followMode = false;
        } else {
            switch (whitelistMode) {
                case TARGET -> {
                    players    = inList;
                    followMode = false;
                }
                case IGNORE -> {
                    players    = outList;
                    followMode = false;
                }
                case FOLLOW -> {
                    if (!outList.isEmpty()) {
                        players    = outList;
                        followMode = false;
                    } else {
                        players    = inList;
                        followMode = true;
                    }
                }
                default -> {
                    players    = allPlayers;
                    followMode = false;
                }
            }
        }

        List<CommanderBlockEntity.CommanderHit> hostileCommanders = List.of();
        if (playerFilterData.isEnabled(TargetCategory.ENEMY_COMMANDERS)) {
            List<CommanderBlockEntity.CommanderHit> nearbyCommanders =
                    CommanderBlockEntity.findCommandersInRadius(searchLevel, pos, worldCenter, (int) Math.ceil(r), null);
            if (!nearbyCommanders.isEmpty()) {
                LOGGER.info("[MachineSoul] doScan pos={} findCommandersInRadius found {} commander(s) total (before friendly-filter): [{}]",
                        worldPosition, nearbyCommanders.size(),
                        nearbyCommanders.stream()
                                .map(h -> h.commander.getBlockPos() + " allianceKey='" + h.commander.getAllianceKey() + "' worldPos=" + h.worldPos)
                                .reduce((a, b) -> a + ", " + b).orElse(""));
                hostileCommanders = new ArrayList<>();
                for (CommanderBlockEntity.CommanderHit hit : nearbyCommanders) {
                    if (commanderFilterData.isFriendly(hit.commander.getAllianceKey())) continue;
                    double dist = hit.worldPos.distanceTo(worldCenter);
                    if (dist <= r) hostileCommanders.add(hit);
                }
                if (followMode && !hostileCommanders.isEmpty()) {
                    LOGGER.info("[MachineSoul] doScan pos={} hostile commander detected during FOLLOW -> interrupting follow, switching to combat",
                            worldPosition);
                    followMode = false;
                    players = List.of();
                }
            }
        }

        if (players.isEmpty() && hostileCommanders.isEmpty()) { deactivateAll(); return; }

        List<LivingEntity> allowedMobs = searchLevel.getEntitiesOfClass(LivingEntity.class, box,
                le -> !(le instanceof Player) && le.isAlive() && !le.isRemoved()
                        && le.position().distanceTo(worldCenter) <= r
                        && playerFilterData.isAllowed(le));

        List<LivingEntity> hostileMobs = new ArrayList<>();
        List<LivingEntity> passiveMobs = new ArrayList<>();
        for (LivingEntity le : allowedMobs) {
            if (isHostileLike(le)) hostileMobs.add(le); else passiveMobs.add(le);
        }

        if (!hostileMobs.isEmpty()) {
            LOGGER.info("[MachineSoul] doScan pos={} found {} hostile mob(s): [{}]",
                    worldPosition, hostileMobs.size(),
                    hostileMobs.stream().map(m -> m.getType().toString() + "@" + m.blockPosition())
                            .reduce((a, b) -> a + ", " + b).orElse(""));
            if (followMode) {
                LOGGER.info("[MachineSoul] doScan pos={} hostile mob detected during FOLLOW -> interrupting follow, switching to combat",
                        worldPosition);
                followMode = false;
                players = List.of();
            }
        }

        if (players.isEmpty() && hostileCommanders.isEmpty()
                && hostileMobs.isEmpty() && passiveMobs.isEmpty()) { deactivateAll(); return; }

        Player  nearestPlayer    = players.stream()
                .min(Comparator.comparingDouble(p -> p.position().distanceToSqr(worldCenter)))
                .orElse(null);
        CommanderBlockEntity.CommanderHit nearestCommander = hostileCommanders.stream()
                .min(Comparator.comparingDouble(h -> h.worldPos.distanceToSqr(worldCenter)))
                .orElse(null);
        LivingEntity nearestHostileMob = hostileMobs.stream()
                .min(Comparator.comparingDouble(m -> m.position().distanceToSqr(worldCenter)))
                .orElse(null);
        LivingEntity nearestPassiveMob = passiveMobs.stream()
                .min(Comparator.comparingDouble(m -> m.position().distanceToSqr(worldCenter)))
                .orElse(null);

        double playerDistSq    = nearestPlayer      != null ? nearestPlayer.position().distanceToSqr(worldCenter)      : Double.MAX_VALUE;
        double commanderDistSq = nearestCommander   != null ? nearestCommander.worldPos.distanceToSqr(worldCenter)     : Double.MAX_VALUE;
        double hostileMobDistSq = nearestHostileMob != null ? nearestHostileMob.position().distanceToSqr(worldCenter)  : Double.MAX_VALUE;

        Object pickedTarget;
        if (nearestCommander != null) {
            pickedTarget = nearestCommander;
        } else if (nearestHostileMob != null && nearestPlayer != null) {
            pickedTarget = hostileMobDistSq <= playerDistSq ? nearestHostileMob : nearestPlayer;
        } else if (nearestHostileMob != null) {
            pickedTarget = nearestHostileMob;
        } else if (nearestPlayer != null) {
            pickedTarget = nearestPlayer;
        } else if (nearestPassiveMob != null) {
            pickedTarget = nearestPassiveMob;
        } else {
            pickedTarget = null;
        }

        if (!hostileCommanders.isEmpty() || !hostileMobs.isEmpty() || nearestPlayer != null || nearestPassiveMob != null) {
            LOGGER.info("[MachineSoul] doScan TARGET SELECT pos={} hostileCommandersFound={} hostileMobsFound={} passiveMobsFound={} nearestPlayer={} playerDistSq={} nearestCommanderWorldPos={} commanderDistSq={} nearestHostileMob={} hostileMobDistSq={} -> picking {}",
                    worldPosition, hostileCommanders.size(), hostileMobs.size(), passiveMobs.size(),
                    nearestPlayer != null ? nearestPlayer.getGameProfile().getName() : "none",
                    playerDistSq == Double.MAX_VALUE ? "N/A" : String.format("%.1f", playerDistSq),
                    nearestCommander != null ? nearestCommander.worldPos : "N/A",
                    commanderDistSq == Double.MAX_VALUE ? "N/A" : String.format("%.1f", commanderDistSq),
                    nearestHostileMob != null ? nearestHostileMob.getType().toString() : "none",
                    hostileMobDistSq == Double.MAX_VALUE ? "N/A" : String.format("%.1f", hostileMobDistSq),
                    pickedTarget == null ? "NONE"
                            : pickedTarget instanceof CommanderBlockEntity.CommanderHit ? "COMMANDER (priority)"
                            : pickedTarget == nearestHostileMob ? "HOSTILE_MOB"
                            : pickedTarget == nearestPlayer ? "PLAYER"
                            : "PASSIVE_MOB");
        }

        final Vec3 toTarget;
        if (pickedTarget instanceof CommanderBlockEntity.CommanderHit hit) {
            toTarget = hit.worldPos.subtract(worldCenter);
        } else if (pickedTarget instanceof Player player) {
            toTarget = player.position().subtract(worldCenter);
        } else if (pickedTarget instanceof LivingEntity mob) {
            toTarget = mob.position().subtract(worldCenter);
        } else {
            deactivateAll();
            return;
        }
        double targetYawDeg = Math.toDegrees(Math.atan2(-toTarget.x, toTarget.z));
        double yawDiff = wrapDeg(targetYawDeg - facingYawDeg);

        Steer steer = steer(sl, searchLevel, worldCenter, worldFacing, targetYawDeg, facingYawDeg,
                Math.hypot(toTarget.x, toTarget.z));
        double moveYawDiff = wrapDeg(targetYawDeg + steer.offsetDeg() - facingYawDeg);

        double hDist = Math.sqrt(toTarget.x * toTarget.x + toTarget.z * toTarget.z);
        boolean advancing = false;

        boolean los = steer.direct();
        double stopBound = Math.max(standStillDistance > 0 ? standStillDistance + 1.5 : 0.0,
                keepDistance > 0 ? keepDistance + 1.5 : 0.0);

        if (los && keepDistance > 0 && hDist < keepDistance - 1.5) {
            setSignalActive(CommandRole.MOVE_FORWARD,  false, sl);
            setSignalActive(CommandRole.MOVE_BACKWARD, true,  sl);
            setSignalActive(CommandRole.MOVE_UP,       false, sl);
            setSignalActive(CommandRole.MOVE_DOWN,     false, sl);

        } else if (los && standStillDistance > 0
                && hDist <= standStillDistance + 1.5
                && hDist >= (keepDistance > 0 ? keepDistance - 1.5 : 0.0)) {
            setSignalActive(CommandRole.MOVE_FORWARD,  false, sl);
            setSignalActive(CommandRole.MOVE_BACKWARD, false, sl);
            setSignalActive(CommandRole.MOVE_UP,       false, sl);
            setSignalActive(CommandRole.MOVE_DOWN,     false, sl);

        } else if (los && stopBound > 0 && hDist > stopBound && hDist <= stopBound + ALIGN_MARGIN
                && Math.abs(yawDiff) > stopFov) {
            setSignalActive(CommandRole.MOVE_FORWARD,  false, sl);
            setSignalActive(CommandRole.MOVE_BACKWARD, false, sl);
            setSignalActive(CommandRole.MOVE_UP,       false, sl);
            setSignalActive(CommandRole.MOVE_DOWN,     false, sl);

        } else if (keepDistance > 0 && hDist > keepDistance + 1.5) {
            advancing = true;
            setSignalActive(CommandRole.MOVE_FORWARD,  true,  sl);
            setSignalActive(CommandRole.MOVE_BACKWARD, false, sl);
            double dy3 = toTarget.y;
            double vDeadband3 = 2.0;
            if      (dy3 >  vDeadband3) { setSignalActive(CommandRole.MOVE_UP,   true,  sl); setSignalActive(CommandRole.MOVE_DOWN, false, sl); }
            else if (dy3 < -vDeadband3) { setSignalActive(CommandRole.MOVE_UP,   false, sl); setSignalActive(CommandRole.MOVE_DOWN, true,  sl); }
            else                        { setSignalActive(CommandRole.MOVE_UP,   false, sl); setSignalActive(CommandRole.MOVE_DOWN, false, sl); }

        } else {
            advancing = hDist > 5.0;
            setSignalActive(CommandRole.MOVE_FORWARD,  advancing, sl);
            setSignalActive(CommandRole.MOVE_BACKWARD, false,       sl);
            double dy4 = toTarget.y;
            double vDeadband4 = 2.0;
            if      (dy4 >  vDeadband4) { setSignalActive(CommandRole.MOVE_UP,   true,  sl); setSignalActive(CommandRole.MOVE_DOWN, false, sl); }
            else if (dy4 < -vDeadband4) { setSignalActive(CommandRole.MOVE_UP,   false, sl); setSignalActive(CommandRole.MOVE_DOWN, true,  sl); }
            else                        { setSignalActive(CommandRole.MOVE_UP,   false, sl); setSignalActive(CommandRole.MOVE_DOWN, false, sl); }
        }

        if (!steer.forwardOk() || (steer.planned() && Math.abs(moveYawDiff) > stopFov)) setSignalActive(CommandRole.MOVE_FORWARD, false, sl);

        double turnDiff = advancing ? moveYawDiff : wrapDeg(targetYawDeg - facingYawDeg);
        if (Math.abs(turnDiff) > (advancing && !steer.forwardOk() ? Math.min(stopFov, TURN_DEADBAND_BLOCKED_DEG) : stopFov)) {
            if (turnDiff > 0) {
                setSignalActive(CommandRole.MOVE_RIGHT, true,  sl);
                setSignalActive(CommandRole.MOVE_LEFT,  false, sl);
            } else {
                setSignalActive(CommandRole.MOVE_LEFT,  true,  sl);
                setSignalActive(CommandRole.MOVE_RIGHT, false, sl);
            }
        } else {
            setSignalActive(CommandRole.MOVE_LEFT,  false, sl);
            setSignalActive(CommandRole.MOVE_RIGHT, false, sl);
        }

        boolean inActionFov = !followMode && Math.abs(wrapDeg(yawDiff)) <= attackFov;
        setSignalActive(CommandRole.FIRE, inActionFov, sl);
    }

    private record Steer(double offsetDeg, boolean forwardOk, boolean planned, boolean direct) {
        static final Steer FREE = new Steer(0, true, false, true);
    }

    private Steer steer(ServerLevel sl, ServerLevel terrain, Vec3 center, Vec3 facing,
                        double targetYaw, double facingYaw, double hDist) {
        Vec3 fwd = new Vec3(facing.x, 0, facing.z);
        if (cachedSubLevel == null || hDist < 2.0 || fwd.lengthSqr() < 1e-6) { path = List.of(); return Steer.FREE; }
        long now = sl.getGameTime();
        if (now - extentTime >= EXTENT_INTERVAL) {
            extentTime = now;
            extent = SableCompat.structureExtent(sl, worldPosition, center, fwd.normalize());
        }
        SableCompat.Extent ext = extent;
        if (ext == null) { path = List.of(); return Steer.FREE; }

        double reach = Math.max(ext.front(), ext.halfWidth());
        double max   = Math.min(hDist, reach + PATH_LOOKAHEAD);
        double need  = Math.min(max, reach + PATH_MARGIN);
        DoubleUnaryOperator run = yaw -> clearRun(terrain, center, yaw, max, ext);
        double lineMax = Math.min(hDist, PLAN_RANGE);
        if (clearRun(terrain, center, targetYaw, lineMax, ext) >= lineMax) {
            path = List.of();
            return new Steer(0, run.applyAsDouble(targetYaw) >= need && run.applyAsDouble(facingYaw) >= need, false, true);
        }
        Vec3 wp = waypoint(terrain, center, fwd, ext, targetYaw, hDist, sl.getGameTime());
        if (wp != null) {
            double wpDist = Math.hypot(wp.x - center.x, wp.z - center.z);
            double wpYaw = Math.toDegrees(Math.atan2(-(wp.x - center.x), wp.z - center.z));
            boolean ok = run.applyAsDouble(facingYaw) >= Math.min(need, wpDist);
            LOGGER.info("[MachineSoul][steer] pos={} PLAN hDist={} wps={} wpYawErr={} forwardOk={}",
                    worldPosition, String.format("%.1f", hDist), path.size(), String.format("%.0f", wrapDeg(wpYaw - facingYaw)), ok);
            return new Steer(wrapDeg(wpYaw - targetYaw), ok, true, false);
        }
        HeadingPicker.Pick pick = HeadingPicker.pick(run, targetYaw, max, dodgeSign);
        if (pick.offsetDeg() != 0) dodgeSign = pick.offsetDeg() > 0 ? 1 : -1;
        boolean forwardOk = pick.run() >= need && run.applyAsDouble(facingYaw) >= need;
        LOGGER.info("[MachineSoul][steer] pos={} PICK hDist={} offset={} pickRun={} need={} forwardOk={}",
                worldPosition, String.format("%.1f", hDist), pick.offsetDeg(), String.format("%.1f", pick.run()),
                String.format("%.1f", need), forwardOk);
        return new Steer(pick.offsetDeg(), forwardOk, false, false);
    }

    @Nullable
    private Vec3 waypoint(ServerLevel terrain, Vec3 c, Vec3 fwd, SableCompat.Extent e, double targetYaw, double hDist, long now) {
        double rad = Math.toRadians(targetYaw), range = Math.min(hDist, PLAN_RANGE);
        Vec3 goal = new Vec3(c.x - Math.sin(rad) * range, c.y, c.z + Math.cos(rad) * range);
        boolean replan = path.isEmpty() || now - pathTime >= PLAN_INTERVAL
                || Math.hypot(goal.x - pathGoal.x, goal.z - pathGoal.z) > PLAN_GOAL_SHIFT;
        if (!replan) {
            while (!path.isEmpty()) {
                Vec3 w = path.get(0);
                double d = Math.hypot(w.x - c.x, w.z - c.z);
                boolean reached = d < WP_REACH
                        || (path.size() > 1 && wpClear(terrain, c, e, path.get(1)));
                if (!reached) break;
                path = path.subList(1, path.size());
            }
            replan = path.isEmpty() || !wpClear(terrain, c, e, path.get(0));
        }
        if (replan) {
            path = planPath(terrain, c, fwd, e, goal);
            pathGoal = goal;
            pathTime = now;
        }
        return path.isEmpty() ? null : path.get(0);
    }

    private static boolean wpClear(ServerLevel lv, Vec3 c, SableCompat.Extent e, Vec3 w) {
        double d = Math.hypot(w.x - c.x, w.z - c.z);
        return d < 1.0 || clearRun(lv, c, Math.toDegrees(Math.atan2(-(w.x - c.x), w.z - c.z)), d, e) >= d;
    }

    private List<Vec3> planPath(ServerLevel lv, Vec3 c, Vec3 fwd, SableCompat.Extent e, Vec3 goal) {
        int r = Math.max(0, (int) Math.ceil((e.halfWidth() - CELL / 2) / CELL));
        int y0 = (int) Math.floor(c.y - e.below() + STEP_HEIGHT), y1 = (int) Math.floor(c.y + e.above());
        Map<Long, Boolean> solid = new HashMap<>();
        PathPlanner.Grid grid = (x, z) -> {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    final int cx = x + dx, cz = z + dz;
                    if (solid.computeIfAbsent(((long) cx << 32) ^ (cz & 0xffffffffL),
                            k -> cellSolid(lv, cx, cz, y0, y1))) return true;
                }
            }
            return false;
        };
        List<int[]> cells = PathPlanner.plan(cell(c.x), cell(c.z), Math.atan2(fwd.z, fwd.x), cell(goal.x), cell(goal.z),
                grid, PLAN_MAX_EXPAND, TURN_WEIGHT);
        List<Vec3> out = new ArrayList<>(cells.size());
        for (int[] p : cells) out.add(new Vec3(p[0] * CELL, c.y, p[1] * CELL));
        return out;
    }

    private static int cell(double v) { return (int) Math.floor(v / CELL + 0.5); }

    private static boolean cellSolid(ServerLevel lv, int cx, int cz, int y0, int y1) {
        for (int bx = (int) (cx * CELL - 1); bx <= (int) (cx * CELL); bx++) {
            for (int bz = (int) (cz * CELL - 1); bz <= (int) (cz * CELL); bz++) {
                for (int y = y0; y <= y1; y++) {
                    BlockPos p = new BlockPos(bx, y, bz);
                    if (lv.hasChunkAt(p) && !lv.getBlockState(p).getCollisionShape(lv, p).isEmpty()) return true;
                }
            }
        }
        return false;
    }

    private static double clearRun(ServerLevel lv, Vec3 c, double yawDeg, double max, SableCompat.Extent e) {
        double rad = Math.toRadians(yawDeg);
        double fx = -Math.sin(rad), fz = Math.cos(rad);
        double y0 = c.y - e.below() + STEP_HEIGHT, y1 = c.y + e.above();
        for (int d = 1; d <= max; d++) {
            for (double w = -e.halfWidth(); w <= e.halfWidth(); w += 2.0) {
                for (double y = y0; y <= y1; y += 2.0) {
                    BlockPos p = BlockPos.containing(c.x + fx * d + fz * w, y, c.z + fz * d - fx * w);
                    if (lv.hasChunkAt(p) && !lv.getBlockState(p).getCollisionShape(lv, p).isEmpty()) return d - 1;
                }
            }
        }
        return max;
    }

    private void setSignalActive(CommandRole role, boolean active, ServerLevel sl) {
        if (active) activateSignal(role, sl);
        else deactivateSignal(role);
    }

    private boolean pruneEmptyDirectTargets(CommandRole role, List<DirectTarget> targets, ServerLevel sl) {
        boolean removed = targets.removeIf(t -> {
            BlockPos pos = worldPosition.offset(t.offset());
            return sl.hasChunkAt(pos) && sl.getBlockState(pos).isAir();
        });
        if (!removed) return false;
        if (targets.isEmpty()) directTargets.remove(role);
        syncBindings();
        setChanged();
        sl.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        return true;
    }

    private void activateDirectTargets(CommandRole role, ServerLevel sl) {
        List<DirectTarget> targets = directTargets.get(role);
        if (targets == null || SoulDirectSignals.isActive(sl, worldPosition, role)) return;
        if (pruneEmptyDirectTargets(role, targets, sl)) {
            targets = directTargets.get(role);
            if (targets == null) return;
        }
        List<SoulDirectSignals.Face> faces = new ArrayList<>(targets.size());
        for (DirectTarget t : targets) {
            faces.add(SoulDirectSignals.Face.of(worldPosition.offset(t.offset()), t.face()));
        }
        SoulDirectSignals.activate(sl, worldPosition, role, faces);
    }

    private void activateSignal(CommandRole role, ServerLevel sl) {
        activateDirectTargets(role, sl);
        CommandSlot slot = slots.get(role);
        if (!slot.isAssigned()) return;
        Couple<Frequency> freq = slot.toFrequency();
        if (freq == null) return;

        BlockPos signalPos = BlockPos.containing(getWorldCenter());

        ActiveSignal existing = activeSignals.get(role);
        if (existing != null && existing.isAlive()) {
            existing.updatePosition(signalPos);
            return;
        }
        if (existing != null) {
            Create.REDSTONE_LINK_NETWORK_HANDLER.removeFromNetwork(sl, existing);
            activeSignals.remove(role);
        }
        ActiveSignal signal = new ActiveSignal(signalPos, freq);
        Create.REDSTONE_LINK_NETWORK_HANDLER.addToNetwork(sl, signal);
        activeSignals.put(role, signal);
    }

    private void deactivateSignal(CommandRole role) {
        if (level != null) SoulDirectSignals.deactivate(level, worldPosition, role);
        ActiveSignal signal = activeSignals.remove(role);
        if (signal == null) return;
        signal.kill();
        if (level instanceof ServerLevel sl) {
            Create.REDSTONE_LINK_NETWORK_HANDLER.removeFromNetwork(sl, signal);
        }
    }

    private void deactivateAll() {
        for (CommandRole role : CommandRole.values()) deactivateSignal(role);
    }

    @Override
    public void setRemoved() {
        deactivateAll();
        if (creativeLocked && level instanceof ServerLevel sl) HiddenSynaxisSync.set(sl, worldPosition, false);
        if ((destroyStructure || destroySynaxis) && level instanceof ServerLevel sl && SableCompat.isAvailable()
                && !sl.getBlockState(worldPosition).is(ModBlocks.MACHINE_SOUL.get())) {
            final BlockPos p = worldPosition;
            final boolean all = destroyStructure;
            sl.getServer().execute(() -> {
                if (all) SableCompat.destroyStructure(sl, p);
                else SableCompat.destroyBlocksOfNamespace(sl, p, "synaxis");
            });
        }
        if (level != null) SoulDirectSignals.clearBindings(level, worldPosition);
        super.setRemoved();
    }

    @Override
    public void onChunkUnloaded() {
        deactivateAll();
        if (level != null) SoulDirectSignals.clearBindings(level, worldPosition);
        super.onChunkUnloaded();
    }

    private void doGuiLinkCheck(ServerLevel sl) {
        Map<CommandRole, Boolean> result = new EnumMap<>(CommandRole.class);

        for (CommandRole role : CommandRole.values()) {
            CommandSlot slot = slots.get(role);
            boolean found = false;
            if (slot.isAssigned()) {
                Couple<Frequency> freq = slot.toFrequency();
                if (freq != null) {
                    found = isLinkPresentInRadius(sl, freq, LINK_SEARCH_RADIUS);
                }
            }
            result.put(role, found);
        }

        SyncMachineSoulStatusPacket packet = new SyncMachineSoulStatusPacket(result);
        Iterator<UUID> it = viewingPlayers.iterator();
        while (it.hasNext()) {
            UUID uuid = it.next();
            ServerPlayer sp = sl.getServer().getPlayerList().getPlayer(uuid);
            if (sp == null) { it.remove(); continue; }
            PacketDistributor.sendToPlayer(sp, packet);
        }
    }

    private boolean isLinkPresentInRadius(ServerLevel sl, Couple<Frequency> freq, int radius) {
        IRedstoneLinkable probe = new IRedstoneLinkable() {
            @Override public int getTransmittedStrength()        { return 0; }
            @Override public void setReceivedStrength(int power) { }
            @Override public boolean isListening()               { return false; }
            @Override public boolean isAlive()                   { return false; }
            @Override public BlockPos getLocation()              { return worldPosition; }
            @Override public Couple<Frequency> getNetworkKey()   { return freq; }
        };

        Set<IRedstoneLinkable> network =
                Create.REDSTONE_LINK_NETWORK_HANDLER.getNetworkOf(sl, probe);
        if (network == null || network.isEmpty()) return false;

        double radiusSq = (double) radius * radius;
        Vec3 center = getWorldCenter();

        for (IRedstoneLinkable link : network) {
            if (link == probe || !link.isAlive()) continue;
            BlockPos lp = link.getLocation();
            double dx = lp.getX() - center.x;
            double dy = lp.getY() - center.y;
            double dz = lp.getZ() - center.z;
            if (dx*dx + dy*dy + dz*dz <= radiusSq) return true;
        }
        return false;
    }

    private static boolean isHostileLike(LivingEntity entity) {
        if (entity.getType().is(com.yourname.cbcautotarget.CBCAutoTargetTags.NEUTRAL_ENTITIES)) {
            if (entity instanceof net.minecraft.world.entity.NeutralMob neutralMob) {
                return neutralMob.isAngry();
            }
            if (entity instanceof net.minecraft.world.entity.Mob mob) {
                LivingEntity target = mob.getTarget();
                return target != null && target.isAlive();
            }
            return false;
        }
        if (entity instanceof Monster) return true;
        MobCategory cat = entity.getType().getCategory();
        if (cat == MobCategory.MONSTER) return true;
        if (entity.getType().is(com.yourname.cbcautotarget.CBCAutoTargetTags.TARGETED_ENTITIES)) return true;
        if (entity instanceof net.minecraft.world.entity.animal.Animal
                || entity instanceof net.minecraft.world.entity.npc.AbstractVillager) return false;
        if (cat == MobCategory.CREATURE || cat == MobCategory.AMBIENT
                || cat == MobCategory.WATER_CREATURE || cat == MobCategory.WATER_AMBIENT
                || cat == MobCategory.UNDERGROUND_WATER_CREATURE) return false;
        var attackAttr = entity.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE);
        return attackAttr != null && attackAttr.getBaseValue() > 0.0;
    }

    private void triggerNearestCommander(ServerLevel sl) {
        Vec3 worldCenter = getWorldCenter();
        ServerLevel searchLevel = getPlayerSearchLevel(sl);
        List<CommanderBlockEntity.CommanderHit> commanders =
                CommanderBlockEntity.findCommandersInRadius(searchLevel, worldPosition, worldCenter, 32, null);
        if (commanders.isEmpty()) return;
        commanders.stream()
                .min(Comparator.comparingDouble(h -> h.worldPos.distanceToSqr(worldCenter)))
                .map(h -> h.commander)
                .ifPresent(CommanderBlockEntity::broadcastActivate);
    }

    @Nullable private CompoundTag schematicBackup = null;
    private HolderLookup.Provider schematicBackupRegistries = null;

    public void writeSafeNbt(CompoundTag tag, HolderLookup.Provider registries) {
        LOGGER.info("[MachineSoul] writeSafeNbt CALLED pos={} | slotsBefore={} backupHeld={}",
                worldPosition, describeSlots(), schematicBackup != null);
        saveSlotsToTag(tag, registries);
        tag.putInt("DetectionRadius", detectionRadius);
        tag.putInt("KeepDistance", keepDistance);
        tag.putInt("StandStillDistance", standStillDistance);
        tag.putInt("StopFov", stopFov);
        tag.putInt("AttackFov", attackFov);
        tag.putBoolean("SearchActive", true);
        tag.putBoolean("RequireSubLevel", requireSubLevel);
        tag.putBoolean("GyroStabilization", gyroStabilizationActive);
        tag.putBoolean("CreativeLocked", creativeLocked);
        tag.putBoolean("DestroySynaxis", destroySynaxis);
        tag.putBoolean("DestroyStructure", destroyStructure);
        tag.putBoolean("TargetPlayers", targetPlayers);
        {
            CompoundTag pf = new CompoundTag();
            playerFilterData.saveToNBT(pf);
            pf.putInt("WhitelistMode", whitelistMode.id());
            tag.put("PlayerFilter", pf);
        }
        {
            CompoundTag cf = new CompoundTag();
            commanderFilterData.saveToNBT(cf);
            tag.put("CommanderFilter", cf);
        }
        schematicBackup = null;
        schematicBackupRegistries = null;
        LOGGER.info("[MachineSoul] writeSafeNbt DONE pos={} | tagKeys={}", worldPosition, tag.getAllKeys());
    }

    private void saveSlotsToTag(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag slotsTag = new ListTag();
        for (CommandSlot slot : slots.values()) slotsTag.add(slot.save(registries));
        tag.put("CommandSlots", slotsTag);
        ListTag directTag = new ListTag();
        directTargets.forEach((role, list) -> {
            for (DirectTarget t : list) {
                CompoundTag e = new CompoundTag();
                e.putString("Role", role.name());
                e.putInt("X", t.offset().getX());
                e.putInt("Y", t.offset().getY());
                e.putInt("Z", t.offset().getZ());
                e.putByte("Face", (byte) t.face().get3DDataValue());
                directTag.add(e);
            }
        });
        tag.put("DirectTargets", directTag);
    }

    private void loadDirectTargets(ListTag directTag) {
        directTargets.clear();
        for (int i = 0; i < directTag.size(); i++) {
            CompoundTag e = directTag.getCompound(i);
            CommandRole role;
            try {
                role = CommandRole.valueOf(e.getString("Role"));
            } catch (IllegalArgumentException ex) {
                continue;
            }
            directTargets.computeIfAbsent(role, r -> new ArrayList<>()).add(new DirectTarget(
                    new BlockPos(e.getInt("X"), e.getInt("Y"), e.getInt("Z")),
                    Direction.from3DDataValue(e.getByte("Face"))));
        }
        syncBindings();
    }

    private void loadSlotsFromTag(CompoundTag tag, HolderLookup.Provider registries) {
        if (tag.contains("CommandSlots", Tag.TAG_LIST)) {
            ListTag slotsTag = tag.getList("CommandSlots", Tag.TAG_COMPOUND);
            for (int i = 0; i < slotsTag.size(); i++) {
                CompoundTag entry = slotsTag.getCompound(i);
                String roleName = entry.getString("Role");
                CommandRole role;
                try {
                    role = CommandRole.valueOf(roleName);
                } catch (IllegalArgumentException e) {
                    LOGGER.warn("[MachineSoul] Unknown CommandRole '{}' in NBT — skipped", roleName);
                    continue;
                }
                CommandSlot slot = CommandSlot.load(entry, registries);
                slots.put(slot.role, slot);
            }
            if (tag.contains("DirectTargets", Tag.TAG_LIST)) {
                loadDirectTargets(tag.getList("DirectTargets", Tag.TAG_COMPOUND));
            }
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        saveSlotsToTag(tag, registries);
        tag.putInt("DetectionRadius", detectionRadius);
        tag.putInt("KeepDistance", keepDistance);
        tag.putInt("StandStillDistance", standStillDistance);
        tag.putInt("StopFov", stopFov);
        tag.putInt("AttackFov", attackFov);
        tag.putBoolean("SearchActive", targetSearchActive);
        tag.putBoolean("RequireSubLevel", requireSubLevel);
        tag.putBoolean("GyroStabilization", gyroStabilizationActive);
        tag.putBoolean("CreativeLocked", creativeLocked);
        tag.putBoolean("DestroySynaxis", destroySynaxis);
        tag.putBoolean("DestroyStructure", destroyStructure);
        tag.putBoolean("TargetPlayers", targetPlayers);
        {
            CompoundTag pf = new CompoundTag();
            playerFilterData.saveToNBT(pf);
            pf.putInt("WhitelistMode", whitelistMode.id());
            tag.put("PlayerFilter", pf);
        }
        {
            CompoundTag cf = new CompoundTag();
            commanderFilterData.saveToNBT(cf);
            tag.put("CommanderFilter", cf);
        }
        LOGGER.info("[MachineSoul] saveAdditional pos={} slots=[{}] radius={} searchActive={} targetPlayers={} filterMask={}",
                worldPosition, describeSlots(), detectionRadius, targetSearchActive, targetPlayers, playerFilterData.getMask());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        boolean hasSlots = tag.contains("CommandSlots", Tag.TAG_LIST);
        LOGGER.info("[MachineSoul] loadAdditional pos={} hasCommandSlots={} tagKeys={} backupHeld={} | caller={}",
                worldPosition, hasSlots, tag.getAllKeys(), schematicBackup != null,
                callerClassName());
        if (hasSlots) {
            loadSlotsFromTag(tag, registries);
            if (tag.contains("DetectionRadius")) {
                detectionRadius = tag.getInt("DetectionRadius");
            }
            if (tag.contains("KeepDistance")) {
                keepDistance = tag.getInt("KeepDistance");
            }
            if (tag.contains("StandStillDistance")) {
                standStillDistance = tag.getInt("StandStillDistance");
            }
            if (tag.contains("StopFov")) {
                stopFov = Math.max(MIN_FOV_DEG, Math.min(MAX_FOV_DEG, tag.getInt("StopFov")));
            }
            if (tag.contains("AttackFov")) {
                attackFov = Math.max(MIN_FOV_DEG, Math.min(MAX_FOV_DEG, tag.getInt("AttackFov")));
            }
            targetSearchActive = !tag.contains("SearchActive") || tag.getBoolean("SearchActive");
            requireSubLevel = tag.contains("RequireSubLevel") && tag.getBoolean("RequireSubLevel");
            gyroStabilizationActive = tag.contains("GyroStabilization") && tag.getBoolean("GyroStabilization");
            creativeLocked = tag.contains("CreativeLocked") && tag.getBoolean("CreativeLocked");
            destroySynaxis = tag.contains("DestroySynaxis") && tag.getBoolean("DestroySynaxis");
            destroyStructure = tag.contains("DestroyStructure") && tag.getBoolean("DestroyStructure");
            targetPlayers = !tag.contains("TargetPlayers") || tag.getBoolean("TargetPlayers");
            if (tag.contains("PlayerFilter", Tag.TAG_COMPOUND)) {
                CompoundTag pf = tag.getCompound("PlayerFilter");
                playerFilterData.loadFromNBT(pf);
                whitelistMode = pf.contains("WhitelistMode")
                        ? WhitelistMode.fromId(pf.getInt("WhitelistMode"))
                        : WhitelistMode.TARGET;
            }
            if (tag.contains("CommanderFilter", Tag.TAG_COMPOUND)) {
                commanderFilterData.loadFromNBT(tag.getCompound("CommanderFilter"));
            }
            schematicBackup = tag.copy();
            schematicBackupRegistries = registries;
            LOGGER.info("[MachineSoul] loadAdditional → REAL DATA path pos={} slots=[{}] radius={} searchActive={} targetPlayers={} filterMask={} hadPlayerFilterTag={}",
                    worldPosition, describeSlots(), detectionRadius, targetSearchActive, targetPlayers,
                    playerFilterData.getMask(), tag.contains("PlayerFilter", Tag.TAG_COMPOUND));
        } else if (schematicBackup != null) {
            LOGGER.info("[MachineSoul] loadAdditional → BACKUP RESTORE path pos={} backupSlots=[{}]",
                    worldPosition, describeSlotsFromTag(schematicBackup, registries));
            loadSlotsFromTag(schematicBackup, schematicBackupRegistries);
            if (schematicBackup.contains("DetectionRadius")) {
                detectionRadius = schematicBackup.getInt("DetectionRadius");
            }
            if (schematicBackup.contains("KeepDistance")) {
                keepDistance = schematicBackup.getInt("KeepDistance");
            }
            if (schematicBackup.contains("StandStillDistance")) {
                standStillDistance = schematicBackup.getInt("StandStillDistance");
            }
            if (schematicBackup.contains("StopFov")) {
                stopFov = Math.max(MIN_FOV_DEG, Math.min(MAX_FOV_DEG, schematicBackup.getInt("StopFov")));
            }
            if (schematicBackup.contains("AttackFov")) {
                attackFov = Math.max(MIN_FOV_DEG, Math.min(MAX_FOV_DEG, schematicBackup.getInt("AttackFov")));
            }
            targetSearchActive = !schematicBackup.contains("SearchActive") || schematicBackup.getBoolean("SearchActive");
            requireSubLevel = schematicBackup.contains("RequireSubLevel") && schematicBackup.getBoolean("RequireSubLevel");
            gyroStabilizationActive = schematicBackup.contains("GyroStabilization") && schematicBackup.getBoolean("GyroStabilization");
            creativeLocked = schematicBackup.contains("CreativeLocked") && schematicBackup.getBoolean("CreativeLocked");
            destroySynaxis = schematicBackup.contains("DestroySynaxis") && schematicBackup.getBoolean("DestroySynaxis");
            destroyStructure = schematicBackup.contains("DestroyStructure") && schematicBackup.getBoolean("DestroyStructure");
            targetPlayers = !schematicBackup.contains("TargetPlayers") || schematicBackup.getBoolean("TargetPlayers");
            if (schematicBackup.contains("PlayerFilter", Tag.TAG_COMPOUND)) {
                CompoundTag pf = schematicBackup.getCompound("PlayerFilter");
                playerFilterData.loadFromNBT(pf);
                whitelistMode = pf.contains("WhitelistMode")
                        ? WhitelistMode.fromId(pf.getInt("WhitelistMode"))
                        : WhitelistMode.TARGET;
            }
            if (schematicBackup.contains("CommanderFilter", Tag.TAG_COMPOUND)) {
                commanderFilterData.loadFromNBT(schematicBackup.getCompound("CommanderFilter"));
            }
            LOGGER.info("[MachineSoul] loadAdditional → BACKUP RESTORE done pos={} slots=[{}] searchActive={} targetPlayers={} filterMask={}",
                    worldPosition, describeSlots(), targetSearchActive, targetPlayers, playerFilterData.getMask());
        } else {
            LOGGER.warn("[MachineSoul] loadAdditional → NO DATA, NO BACKUP pos={} — slots remain as-is: [{}]",
                    worldPosition, describeSlots());
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        syncBindings();
        if (creativeLocked && level instanceof ServerLevel sl) {
            final BlockPos p = worldPosition;
            sl.getServer().execute(() -> HiddenSynaxisSync.set(sl, p, true));
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = super.getUpdateTag(registries);
        saveSlotsToTag(tag, registries);
        tag.putInt("DetectionRadius", detectionRadius);
        tag.putInt("KeepDistance", keepDistance);
        tag.putInt("StandStillDistance", standStillDistance);
        tag.putInt("StopFov", stopFov);
        tag.putInt("AttackFov", attackFov);
        tag.putBoolean("SearchActive", true);
        tag.putBoolean("RequireSubLevel", requireSubLevel);
        tag.putBoolean("CreativeLocked", creativeLocked);
        tag.putBoolean("DestroySynaxis", destroySynaxis);
        tag.putBoolean("DestroyStructure", destroyStructure);
        tag.putBoolean("TargetPlayers", targetPlayers);
        {
            CompoundTag pf = new CompoundTag();
            playerFilterData.saveToNBT(pf);
            pf.putInt("WhitelistMode", whitelistMode.id());
            tag.put("PlayerFilter", pf);
        }
        {
            CompoundTag cf = new CompoundTag();
            commanderFilterData.saveToNBT(cf);
            tag.put("CommanderFilter", cf);
        }
        LOGGER.info("[MachineSoul] getUpdateTag pos={} slots=[{}] filterMask={} whitelistMode={}",
                worldPosition, describeSlots(), playerFilterData.getMask(), whitelistMode);
        return tag;
    }

    @Override
    @Nullable
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider registries) {
        boolean hasSlots = tag.contains("CommandSlots", Tag.TAG_LIST);
        LOGGER.info("[MachineSoul] handleUpdateTag pos={} hasCommandSlots={} tagKeys={} backupHeld={} | caller={}",
                worldPosition, hasSlots, tag.getAllKeys(), schematicBackup != null,
                callerClassName());
        if (tag.contains("CommandSlots", Tag.TAG_LIST)) {
            loadSlotsFromTag(tag, registries);
            if (tag.contains("DetectionRadius")) {
                detectionRadius = tag.getInt("DetectionRadius");
            }
            if (tag.contains("KeepDistance")) {
                keepDistance = tag.getInt("KeepDistance");
            }
            if (tag.contains("StandStillDistance")) {
                standStillDistance = tag.getInt("StandStillDistance");
            }
            if (tag.contains("StopFov")) {
                stopFov = Math.max(MIN_FOV_DEG, Math.min(MAX_FOV_DEG, tag.getInt("StopFov")));
            }
            if (tag.contains("AttackFov")) {
                attackFov = Math.max(MIN_FOV_DEG, Math.min(MAX_FOV_DEG, tag.getInt("AttackFov")));
            }
            targetSearchActive = !tag.contains("SearchActive") || tag.getBoolean("SearchActive");
            requireSubLevel = tag.contains("RequireSubLevel") && tag.getBoolean("RequireSubLevel");
            gyroStabilizationActive = tag.contains("GyroStabilization") && tag.getBoolean("GyroStabilization");
            creativeLocked = tag.contains("CreativeLocked") && tag.getBoolean("CreativeLocked");
            destroySynaxis = tag.contains("DestroySynaxis") && tag.getBoolean("DestroySynaxis");
            destroyStructure = tag.contains("DestroyStructure") && tag.getBoolean("DestroyStructure");
            targetPlayers = !tag.contains("TargetPlayers") || tag.getBoolean("TargetPlayers");
            if (tag.contains("PlayerFilter", Tag.TAG_COMPOUND)) {
                CompoundTag pf = tag.getCompound("PlayerFilter");
                playerFilterData.loadFromNBT(pf);
                whitelistMode = pf.contains("WhitelistMode")
                        ? WhitelistMode.fromId(pf.getInt("WhitelistMode"))
                        : WhitelistMode.TARGET;
            }
            if (tag.contains("CommanderFilter", Tag.TAG_COMPOUND)) {
                commanderFilterData.loadFromNBT(tag.getCompound("CommanderFilter"));
            }
            schematicBackup = tag.copy();
            schematicBackupRegistries = registries;
            LOGGER.info("[MachineSoul] handleUpdateTag → SLOTS LOADED pos={} slots=[{}] searchActive={} targetPlayers={} filterMask={} hadPlayerFilterTag={}",
                    worldPosition, describeSlots(), targetSearchActive, targetPlayers,
                    playerFilterData.getMask(), tag.contains("PlayerFilter", Tag.TAG_COMPOUND));
        } else {
            LOGGER.warn("[MachineSoul] handleUpdateTag → SKIPPED (no CommandSlots) pos={} slots unchanged=[{}] "
                            + "tagHadPlayerFilter={} (IGNORED because CommandSlots missing) currentFilterMask={}",
                    worldPosition, describeSlots(),
                    tag.contains("PlayerFilter", Tag.TAG_COMPOUND), playerFilterData.getMask());
        }
    }

    private String describeSlots() {
        StringBuilder sb = new StringBuilder();
        for (CommandRole role : CommandRole.values()) {
            CommandSlot s = slots.get(role);
            if (sb.length() > 0) sb.append(", ");
            sb.append(role.name()).append(":[");
            sb.append(s.freq0.isEmpty() ? "EMPTY" : s.freq0.getItem().toString());
            sb.append("+");
            sb.append(s.freq1.isEmpty() ? "EMPTY" : s.freq1.getItem().toString());
            sb.append("]");
        }
        return sb.toString();
    }

    private String describeSlotsFromTag(CompoundTag tag, HolderLookup.Provider registries) {
        if (!tag.contains("CommandSlots", Tag.TAG_LIST)) return "<no CommandSlots in tag>";
        StringBuilder sb = new StringBuilder();
        ListTag list = tag.getList("CommandSlots", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            String role = entry.getString("Role");
            ItemStack f0 = ItemStack.parseOptional(registries, entry.getCompound("Freq0"));
            ItemStack f1 = ItemStack.parseOptional(registries, entry.getCompound("Freq1"));
            if (sb.length() > 0) sb.append(", ");
            sb.append(role).append(":[");
            sb.append(f0.isEmpty() ? "EMPTY" : f0.getItem().toString());
            sb.append("+");
            sb.append(f1.isEmpty() ? "EMPTY" : f1.getItem().toString());
            sb.append("]");
        }
        return sb.toString();
    }

    private static String callerClassName() {
        StackTraceElement[] st = Thread.currentThread().getStackTrace();
        if (st.length > 3) {
            StackTraceElement e = st[3];
            return e.getClassName() + "." + e.getMethodName() + ":" + e.getLineNumber();
        }
        return "unknown";
    }

    private static double wrapDeg(double deg) {
        deg = deg % 360.0;
        if (deg > 180.0)   deg -= 360.0;
        if (deg <= -180.0) deg += 360.0;
        return deg;
    }

    private static class ActiveSignal implements IRedstoneLinkable {
        private BlockPos pos;
        private final Couple<Frequency> freq;
        private boolean alive = true;

        ActiveSignal(BlockPos pos, Couple<Frequency> freq) {
            this.pos  = pos;
            this.freq = freq;
        }

        void updatePosition(BlockPos pos) { this.pos = pos; }
        void kill()                        { this.alive = false; }

        @Override public int getTransmittedStrength()        { return alive ? 15 : 0; }
        @Override public void setReceivedStrength(int power) { }
        @Override public boolean isListening()               { return false; }
        @Override public boolean isAlive()                   { return alive; }
        @Override public BlockPos getLocation()              { return pos; }
        @Override public Couple<Frequency> getNetworkKey()   { return freq; }
    }
}