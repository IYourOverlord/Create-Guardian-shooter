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
import com.yourname.cbcautotarget.util.Ground;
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


import java.util.*;
import java.util.function.DoubleUnaryOperator;

import javax.annotation.Nullable;

public class MachineSoulBlockEntity extends BlockEntity implements MenuProvider, BlockEntitySubLevelActor {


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
    private static final int    PLAN_MAX_EXPAND = 2500;
    private static final long   PLAN_INTERVAL   = 40;
    private static final long   PLAN_BACKOFF    = 200;
    private static final int    SNAP_CELLS      = 6;
    private static final double SNAP_HEIGHT     = 8.0;
    private static final int    PLAN_SLICE      = 250;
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

    private boolean walkerNative = false;

    private final com.yourname.cbcautotarget.walker.runtime.WalkerController walker = new com.yourname.cbcautotarget.walker.runtime.WalkerController();
    private final com.yourname.cbcautotarget.walker.runtime.CarryTest carry = new com.yourname.cbcautotarget.walker.runtime.CarryTest();

    private final Set<CommandRole> wanted = EnumSet.noneOf(CommandRole.class);

    @Nullable private BlockPos destination;
    @Nullable private BlockPos chase;

    private String commandSource = "";

    private boolean creativeLocked = false;

    private boolean destroySynaxis = false;

    private boolean destroyStructure = false;

    private final Vector3d gyroPrevAngularVelocityLocal = new Vector3d();
    private final Vector3d gyroLastAppliedImpulseLocal = new Vector3d();
    private final Vector3d gyroFilteredDisturbanceLocal = new Vector3d();
    private boolean gyroHasObservedTick = false;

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

    private int scanCounter     = (int) (Math.random() * SCAN_INTERVAL);
    private int guiCheckCounter = 0;

    private boolean triggerSentThisCycle  = false;
    private boolean wasInSubLevelLastTick = false;

    @Nullable private ServerSubLevel cachedSubLevel = null;
    @Nullable private SableCompat.Extent extent = null;
    private long extentTime = Long.MIN_VALUE / 2;
    private int  dodgeSign  = 1;
    private double dodgeOff = 0;
    private List<Vec3> path = List.of();
    private Vec3 pathGoal = Vec3.ZERO;
    private long pathTime = Long.MIN_VALUE / 2;
    private boolean pathFailed;
    private PathPlanner.Search search;
    private int[] searchAim;
    private double searchY;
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
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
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
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    public boolean isTargetSearchActive() { return targetSearchActive; }

    private boolean redstoneWasPowered = false;

    public void setTargetSearchActive(boolean active) {
        this.targetSearchActive = active;
        if (!active) deactivateAll();
        else carry.unhalt();
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    public boolean isGyroStabilizationActive() { return gyroStabilizationActive; }

    public boolean isWalkerNative() { return walkerNative; }

    public void setWalkerNative(boolean on) {
        this.walkerNative = on;
        if (on) carry.unhalt();
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    @Nullable
    public BlockPos getDestination() { return destination; }

    public void setDestination(String text) {
        String t = text.trim();
        BlockPos next = null;
        if (!t.isEmpty()) {
            if (!t.matches("(-?\\d{1,8}[\\s,]+){2}-?\\d{1,8}")) return;
            String[] v = t.split("[\\s,]+");
            next = new BlockPos(Integer.parseInt(v[0]), Integer.parseInt(v[1]), Integer.parseInt(v[2]));
            if (!Level.isInSpawnableBounds(next)) return;
        }
        destination = next;
        carry.unhalt();
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    private void readDestination(CompoundTag tag) {
        destination = tag.contains("Destination") ? BlockPos.of(tag.getLong("Destination")) : null;
    }

    public String walkerStatusText() {
        if (!carry.status().isEmpty()) return carry.status();
        var st = walker.status();
        return st.state() + (st.reason().isEmpty() ? "" : ": " + st.reason());
    }

    private com.yourname.cbcautotarget.walker.model.WalkCommand walkCommand(ServerLevel sl) {
        if (cachedSubLevel != null && com.yourname.cbcautotarget.walker.drive.SynaxisJointDriver.available()) {
            double[] c = com.yourname.cbcautotarget.walker.drive.SynaxisJointDriver.chairInput(sl, p -> SableCompat.getSubLevelForBlock(sl, p) == cachedSubLevel);
            if (c != null) {
                commandSource = "кресло";
                return new com.yourname.cbcautotarget.walker.model.WalkCommand(c[0], c[1], c[2]);
            }
        }
        commandSource = "сигналы " + wanted;
        double vx = (wanted.contains(CommandRole.MOVE_FORWARD) ? 1 : 0) - (wanted.contains(CommandRole.MOVE_BACKWARD) ? 1 : 0);
        double omega = (wanted.contains(CommandRole.MOVE_RIGHT) ? 1 : 0) - (wanted.contains(CommandRole.MOVE_LEFT) ? 1 : 0);
        return new com.yourname.cbcautotarget.walker.model.WalkCommand(carrying() || omega == 0 ? vx : 0, 0, omega);
    }

    public void setGyroStabilizationActive(boolean active) {
        this.gyroStabilizationActive = active;
        setChanged();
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
        if (level instanceof ServerLevel sl) HiddenSynaxisSync.set(sl, worldPosition, locked);
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    public boolean isRequireSubLevel() { return requireSubLevel; }

    public void setRequireSubLevel(boolean require) {
        this.requireSubLevel = require;
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    public boolean isTargetPlayers() { return targetPlayers; }

    public void setTargetPlayers(boolean enabled) {
        this.targetPlayers = enabled;
        if (!enabled) deactivateAll();
        setChanged();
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

        com.yourname.cbcautotarget.walker.WalkerDebug.tick(sl, pos, state);
        var cmd = be.walkerNative ? be.walkCommand(sl) : com.yourname.cbcautotarget.walker.model.WalkCommand.ZERO;
        be.carry.command(cmd, be.commandSource);
        be.walker.serverTick(sl, pos, state.getValue(MachineSoulBlock.FACING), be.walkerNative, cmd);
        if (be.walker.takeCaptured()) be.setChanged();
        if (!be.carrying() && be.carry.release(sl)) {
            be.walker.stop();
            be.setChanged();
        }
        if (be.carry.takeChanged()) be.setChanged();
        if (be.carry.takeForeign()) {
            be.destination = null;
            be.setChanged();
        }
        be.carry.keepLoaded(sl, pos);
        be.carry.destination(be.destination != null ? be.destination : be.chase);
        be.carry.plan(sl);
        be.carry.draw(sl);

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
            be.carry.halt("пропал редстоун");
        } else if (powered && !be.redstoneWasPowered) be.carry.unhalt();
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

        be.advancePlan();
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

    private boolean carrying() {
        return walkerNative && com.yourname.cbcautotarget.CBCAutoTargetConfig.WALKER_CARRY.get();
    }

    @Override
    public void sable$physicsTick(ServerSubLevel subLevel, RigidBodyHandle handle, double timeStep) {
        if (carrying()) {
            carry.physicsTick(subLevel, worldPosition, getBlockState().getValue(MachineSoulBlock.FACING), walker, timeStep);
            return;
        }
        if (com.yourname.cbcautotarget.walker.runtime.CarryTest.ledByOther(subLevel.getUniqueId(), carry)) return;
        if (walkerNative && carry.status().isEmpty()) walker.physicsTick(subLevel, handle, worldPosition, timeStep);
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
                hostileCommanders = new ArrayList<>();
                for (CommanderBlockEntity.CommanderHit hit : nearbyCommanders) {
                    if (commanderFilterData.isFriendly(hit.commander.getAllianceKey())) continue;
                    if (cachedSubLevel != null && SableCompat.getSubLevelForBlock(sl, hit.commander.getBlockPos()) == cachedSubLevel) continue;
                    double dist = hit.worldPos.distanceTo(worldCenter);
                    if (dist <= r) hostileCommanders.add(hit);
                }
                if (followMode && !hostileCommanders.isEmpty()) {
                    followMode = false;
                    players = List.of();
                }
            }
        }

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
            if (followMode) {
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

        if (carry.climbed()) {
            double range = Math.max(keepDistance, standStillDistance);
            chase = range > 0 && toTarget.length() <= range + 1.5 ? null : BlockPos.containing(worldCenter.add(toTarget));
            for (CommandRole role : new CommandRole[]{CommandRole.MOVE_FORWARD, CommandRole.MOVE_BACKWARD,
                    CommandRole.MOVE_LEFT, CommandRole.MOVE_RIGHT, CommandRole.MOVE_UP, CommandRole.MOVE_DOWN})
                setSignalActive(role, false, sl);
            setSignalActive(CommandRole.FIRE, !followMode && Math.abs(yawDiff) <= attackFov, sl);
            return;
        }

        Steer steer = steer(sl, searchLevel, worldCenter, worldFacing, targetYawDeg, facingYawDeg,
                Math.hypot(toTarget.x, toTarget.z));
        double moveYawDiff = wrapDeg(targetYawDeg + steer.offsetDeg() - facingYawDeg);

        double hDist = carrying() && Math.max(keepDistance, standStillDistance) > 0
                ? toTarget.length() : Math.sqrt(toTarget.x * toTarget.x + toTarget.z * toTarget.z);
        boolean advancing = false;
        chase = !followMode && hDist > Math.max(5, Math.max(keepDistance, standStillDistance) + 1.5)
                ? BlockPos.containing(worldCenter.add(toTarget)) : null;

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
        if (carry.moving() || cachedSubLevel == null || hDist < 2.0 || fwd.lengthSqr() < 1e-6) { path = List.of(); search = null; return Steer.FREE; }
        long now = sl.getGameTime();
        if (now - extentTime >= EXTENT_INTERVAL) {
            extentTime = now;
            extent = SableCompat.structureExtent(sl, worldPosition, center, fwd.normalize());
        }
        SableCompat.Extent ext = extent;
        if (ext == null) { path = List.of(); search = null; return Steer.FREE; }

        double reach = Math.max(ext.front(), ext.halfWidth());
        double max   = Math.min(hDist, reach + PATH_LOOKAHEAD);
        double need  = Math.min(max, reach + PATH_MARGIN);
        BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();
        Ground gr = new Ground((x, y, z) -> solidAt(terrain, probe.set(x, y, z)), STEP_HEIGHT, ext.below() + ext.above());
        DoubleUnaryOperator run = yaw -> clearRun(gr, center, yaw, max, ext);
        double lineMax = Math.min(hDist, PLAN_RANGE);
        if (clearRun(gr, center, targetYaw, lineMax, ext) >= lineMax) {
            path = List.of();
            pathFailed = false;
            search = null;
            return new Steer(0, run.applyAsDouble(targetYaw) >= need && run.applyAsDouble(facingYaw) >= need, false, true);
        }
        Vec3 wp = waypoint(gr, center, fwd, ext, targetYaw, hDist, sl.getGameTime());
        if (wp != null) {
            double wpDist = Math.hypot(wp.x - center.x, wp.z - center.z);
            double wpYaw = Math.toDegrees(Math.atan2(-(wp.x - center.x), wp.z - center.z));
            boolean ok = run.applyAsDouble(facingYaw) >= Math.min(need, wpDist);
            return new Steer(wrapDeg(wpYaw - targetYaw), ok, true, false);
        }
        HeadingPicker.Pick pick = HeadingPicker.pick(run, targetYaw, max, dodgeSign, dodgeOff);
        dodgeOff = pick.offsetDeg();
        if (dodgeOff != 0) dodgeSign = dodgeOff > 0 ? 1 : -1;
        boolean forwardOk = pick.run() >= need && run.applyAsDouble(facingYaw) >= need;
        return new Steer(pick.offsetDeg(), forwardOk, false, false);
    }

    @Nullable
    private Vec3 waypoint(Ground terrain, Vec3 c, Vec3 fwd, SableCompat.Extent e, double targetYaw, double hDist, long now) {
        double rad = Math.toRadians(targetYaw), range = Math.min(hDist, PLAN_RANGE);
        Vec3 goal = new Vec3(c.x - Math.sin(rad) * range, c.y, c.z + Math.cos(rad) * range);
        boolean shifted = Math.hypot(goal.x - pathGoal.x, goal.z - pathGoal.z) > PLAN_GOAL_SHIFT;
        boolean replan = pathFailed
                ? now - pathTime >= PLAN_BACKOFF || shifted && now - pathTime >= PLAN_INTERVAL
                : path.isEmpty() || now - pathTime >= PLAN_INTERVAL || shifted;
        if (!replan && !path.isEmpty()) {
            while (!path.isEmpty()) {
                Vec3 w = path.get(0);
                double d = Math.hypot(w.x - c.x, w.z - c.z);
                boolean reached = d < WP_REACH
                        || (path.size() > 1 && wpClear(terrain, c, e, path.get(1)));
                if (!reached) break;
                path = path.subList(1, path.size());
            }
            if (!path.isEmpty() && !wpClear(terrain, c, e, path.get(0))) path = List.of();
            replan = !pathFailed && path.isEmpty();
        }
        if (replan && search == null) {
            startPlan(terrain, c, fwd, e, goal);
            pathGoal = goal;
            pathTime = now;
            advancePlan();
        }
        return path.isEmpty() ? null : path.get(0);
    }

    private static boolean wpClear(Ground lv, Vec3 c, SableCompat.Extent e, Vec3 w) {
        double d = Math.hypot(w.x - c.x, w.z - c.z);
        return d < 1.0 || clearRun(lv, c, Math.toDegrees(Math.atan2(-(w.x - c.x), w.z - c.z)), d, e) >= d;
    }

    private void startPlan(Ground gr, Vec3 c, Vec3 fwd, SableCompat.Extent e, Vec3 goal) {
        int r = Math.max(0, (int) Math.ceil((e.halfWidth() - CELL / 2) / CELL)), size = (int) CELL;
        double climb = STEP_HEIGHT, foot = c.y - e.below();
        double start = gr.cellStep(cell(c.x), cell(c.z), size, foot, climb, 2 * climb, 0);
        int[] aim = PathPlanner.nearest(cell(goal.x), cell(goal.z), cell(c.x), cell(c.z), SNAP_CELLS,
                (x, z) -> Double.isNaN(gr.cellStep(x, z, size, foot, SNAP_HEIGHT, SNAP_HEIGHT, r)));
        searchAim = aim;
        searchY = c.y;
        search = new PathPlanner.Search(cell(c.x), cell(c.z), Double.isNaN(start) ? foot : start, Math.atan2(fwd.z, fwd.x), aim[0], aim[1],
                (fx, fz, fh, tx, tz) -> gr.cellStep(tx, tz, size, fh, climb, climb, r), PLAN_MAX_EXPAND, TURN_WEIGHT);
    }

    private void advancePlan() {
        if (search == null) return;
        List<int[]> cells = search.run(PLAN_SLICE);
        if (cells == null) return;
        search = null;
        int[] last = cells.isEmpty() ? null : cells.get(cells.size() - 1);
        pathFailed = last == null || last[0] != searchAim[0] || last[1] != searchAim[1];
        List<Vec3> out = new ArrayList<>(cells.size());
        for (int[] p : cells) out.add(new Vec3(p[0] * CELL, searchY, p[1] * CELL));
        path = out;
    }

    private static int cell(double v) { return (int) Math.floor(v / CELL + 0.5); }

    private static boolean solidAt(ServerLevel lv, BlockPos.MutableBlockPos p) {
        net.minecraft.world.level.chunk.LevelChunk ch = lv.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4);
        return ch == null || !ch.getBlockState(p).getCollisionShape(lv, p).isEmpty();
    }

    private static double clearRun(Ground gr, Vec3 c, double yawDeg, double max, SableCompat.Extent e) {
        double rad = Math.toRadians(yawDeg);
        double fx = -Math.sin(rad), fz = Math.cos(rad), h = c.y - e.below();
        double s0 = gr.surface(c.x, c.z, h, 2 * STEP_HEIGHT, 4 * STEP_HEIGHT);
        if (!Double.isNaN(s0)) h = s0;
        for (int d = 1; d <= max; d++) {
            double s = gr.surface(c.x + fx * d, c.z + fz * d, h, STEP_HEIGHT, STEP_HEIGHT);
            if (Double.isNaN(s)) return d - 1;
            for (double w = -e.halfWidth(); w <= e.halfWidth(); w += 2.0)
                if (!gr.free(c.x + fx * d + fz * w, c.z + fz * d - fx * w, s)) return d - 1;
            h = s;
        }
        return max;
    }

    private void setSignalActive(CommandRole role, boolean active, ServerLevel sl) {
        boolean muted = role != CommandRole.FIRE && carry.moving();
        if (active && !muted) activateSignal(role, sl);
        else deactivateSignal(role);
        if (active && muted) wanted.add(role);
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
        wanted.add(role);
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
        wanted.remove(role);
        if (level != null) SoulDirectSignals.deactivate(level, worldPosition, role);
        ActiveSignal signal = activeSignals.remove(role);
        if (signal == null) return;
        signal.kill();
        if (level instanceof ServerLevel sl) {
            Create.REDSTONE_LINK_NETWORK_HANDLER.removeFromNetwork(sl, signal);
        }
    }

    private void deactivateAll() {
        search = null;
        chase = null;
        for (CommandRole role : CommandRole.values()) deactivateSignal(role);
    }

    @Override
    public void setRemoved() {
        if (level instanceof ServerLevel sl && SableCompat.isAvailable() && !sl.getBlockState(worldPosition).is(ModBlocks.MACHINE_SOUL.get()))
            carry.forceLoad(sl, worldPosition, false);
        walker.stop();
        carry.stop();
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
        walker.stop();
        carry.stop();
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
        saveSlotsToTag(tag, registries);
        tag.putInt("DetectionRadius", detectionRadius);
        tag.putInt("KeepDistance", keepDistance);
        tag.putInt("StandStillDistance", standStillDistance);
        tag.putInt("StopFov", stopFov);
        tag.putInt("AttackFov", attackFov);
        tag.putBoolean("SearchActive", true);
        tag.putBoolean("RequireSubLevel", requireSubLevel);
        tag.putBoolean("GyroStabilization", gyroStabilizationActive);
        tag.putBoolean("WalkerNative", walkerNative);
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
        tag.putBoolean("WalkerNative", walkerNative);
        tag.putString("WalkerPose", walker.savePose());
        carry.save(tag);
        if (destination != null) tag.putLong("Destination", destination.asLong());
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
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("WalkerPose")) walker.loadPose(tag.getString("WalkerPose"));
        carry.load(tag);
        readDestination(tag);
        boolean hasSlots = tag.contains("CommandSlots", Tag.TAG_LIST);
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
            walkerNative = tag.contains("WalkerNative") && tag.getBoolean("WalkerNative");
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
        } else if (schematicBackup != null) {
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
            walkerNative = schematicBackup.contains("WalkerNative") && schematicBackup.getBoolean("WalkerNative");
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
        if (destination != null) tag.putLong("Destination", destination.asLong());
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
        return tag;
    }

    @Override
    @Nullable
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider registries) {
        readDestination(tag);
        boolean hasSlots = tag.contains("CommandSlots", Tag.TAG_LIST);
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
            walkerNative = tag.contains("WalkerNative") && tag.getBoolean("WalkerNative");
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
        }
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