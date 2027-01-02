package com.yourname.cbcautotarget.blockentity;

import com.yourname.cbcautotarget.CBCAutoTarget;
import com.yourname.cbcautotarget.filter.TargetCategory;
import com.yourname.cbcautotarget.filter.TargetFilterData;
import com.yourname.cbcautotarget.CBCAutoTargetConfig;
import com.yourname.cbcautotarget.ModBlocks;
import com.yourname.cbcautotarget.block.ControllerBlock;
import com.yourname.cbcautotarget.compat.SableCompat;
import com.yourname.cbcautotarget.menu.ControllerMenu;
import com.yourname.cbcautotarget.network.SyncWhitelistPacket;
import com.yourname.cbcautotarget.mixin.AccessorCannonProjectile;
import com.yourname.cbcautotarget.util.AimDebug;
import com.yourname.cbcautotarget.util.ArcSolver;
import com.yourname.cbcautotarget.util.BallisticSolver;
import com.yourname.cbcautotarget.util.BigCannonBreechFeeder;
import com.yourname.cbcautotarget.util.CannonAngles;
import com.yourname.cbcautotarget.util.LineOfSightUtil;
import com.yourname.cbcautotarget.util.ShipAimSolver;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.network.PacketDistributor;
import rbasamoyai.createbigcannons.cannon_control.ControlPitchContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;
import rbasamoyai.createbigcannons.cannons.CannonContraptionProviderBlock;
import rbasamoyai.createbigcannons.cannons.big_cannons.IBigCannonBlockEntity;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech.QuickfiringBreechBlockEntity;
import rbasamoyai.createbigcannons.config.CBCConfigs;
import rbasamoyai.createbigcannons.index.CBCMunitionPropertiesHandlers;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.DisintegratingBigCannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.ProjectileBlock;
import rbasamoyai.createbigcannons.munitions.big_cannon.mortar_stone.MortarStoneProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.propellant.BigCartridgeBlock;
import rbasamoyai.createbigcannons.munitions.config.DimensionMunitionPropertiesHandler;
import com.simibubi.create.AllSoundEvents;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.AssemblyException;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class ControllerBlockEntity extends BlockEntity implements MenuProvider, ControlPitchContraption.Block {

    public  static final double PITCH_TOLERANCE         = 1.0;
    private static final int    INVENTORY_SIZE           = 27;
    private static final int    TRANSFER_INTERVAL        = 10;
    private static final int    MIN_FIRE_COOLDOWN        = 20;
    private static final double SHOT_MATCH_MIN_COS       = Math.cos(Math.toRadians(10.0));
    private static final double SHOT_MATCH_MAX_LENGTH    = 32.0;
    private static final double SHOT_MATCH_MAX_OFFSET    = 1.0;
    private static final int    REQUIRED_ALIGNED_TICKS   = 3;
    private static final double AIM_RATE_TOLERANCE_GAIN = 0.5;
    private static final double AIM_RATE_TOLERANCE_MAX  = 4.0;
    private static final int    LOS_GRACE_TICKS_MAX      = 5;
    private static final int    SUBLEVEL_CACHE_INTERVAL  = 40;
    private static final int    LOS_CHECK_INTERVAL       = 10;

    private static final double YAW_DEADBAND_DEG    = 0.15;
    private static final float  YAW_MAX_DEG_PER_TICK = 24.0f;

    private static final float PITCH_DEADBAND_DEG     = 0.1f;
    private static final float PITCH_MAX_DEG_PER_TICK = 24.0f;

    private boolean allowHorizontal = true;
    private boolean allowVertical   = true;
    private boolean indirectFire    = false;

    private static final double ARC_MIN_DISTANCE    = 20.0;
    private static final float  ARC_MAX_ELEVATION   = 89.0f;
    private static final double ARC_PITCH_TOLERANCE = 0.15;
    private static final int    ARC_STEP_TICKS      = 4;
    private static final int    ARC_REJECT_TICKS    = 200;

    private record ArcProfile(double barrel, double speed, double gravity, double drag) {}
    private record ArcAim(double yaw, double pitch, double ticks, double distance,
                          Vec3 muzzle, Vec3 heading, Vec3 platformVelocity) {}
    private record Round(BigCartridgeBlock cartridge, StructureBlockInfo charge,
                         ProjectileBlock<?> projectileBlock, StructureBlockInfo projectile) {}

    private final Map<Object, Long> arcRejected = new HashMap<>();
    private static boolean quadraticDragWarned = false;
    @Nullable private Vec3 debugCandidate;

    private int fireFrequency = 0;

    private static final double FIRE_FREQUENCY_RADIUS    = 5.0;
    private static final double FIRE_FREQUENCY_RADIUS_SQ = FIRE_FREQUENCY_RADIUS * FIRE_FREQUENCY_RADIUS;

    private boolean active         = false;

    private static class MountState {
        PitchOrientedContraptionEntity contraption;
        @Nullable Direction mountFacing;
        @Nullable BlockPos assembledFromPos;

        float cannonYaw, cannonPitch, prevCannonYaw, prevCannonPitch;
        float targetYaw = 0f, targetPitch = 0f;
        boolean yawDirty = false, pitchDirty = false;

        boolean fireRequested = false, cancelRequested = false, broadcastFireRequested = false;
        int fireCooldown = 0;
        int fireHold = 1;
        int alignedTicks = 0;

        boolean hasPrevWantedAim = false;
        float prevWantedYaw = 0f, prevWantedPitch = 0f;

        @Nullable double[] entityAimCache;
        @Nullable Vec3 entityAimCacheMuzzle, entityAimCacheTarget, entityAimCacheRelVel;
        int entityAimCacheAge = 0;

        @Nullable double[] cmdAimCache;
        @Nullable Vec3 cmdAimCacheMuzzle, cmdAimCacheTarget;
        int cmdAimCacheAge = 0;

        @Nullable ArcProfile profile;
        @Nullable Round profileRound;
        final Map<Object, Long> busyUntil = new HashMap<>();
        @Nullable Object arcKey, pendingKey;
        @Nullable ArcAim arcAim;
        Vec3 arcPivot = Vec3.ZERO, arcTarget = Vec3.ZERO;
        int arcAge = 0;
        double yawTolerance = ARC_PITCH_TOLERANCE;

        int vertical() {
            return getContraptionDirection().getStepY();
        }

        float elevation() {
            return CannonAngles.swapPitch(contraption.pitch, vertical(), getContraptionSign());
        }

        void invalidateArcCache() {
            arcKey = null;
            arcAim = null;
        }

        MountState(PitchOrientedContraptionEntity contraption,
                   @Nullable Direction mountFacing,
                   @Nullable BlockPos assembledFromPos) {
            this.contraption = contraption;
            this.mountFacing = mountFacing;
            this.assembledFromPos = assembledFromPos;
        }

        void initAngles(@Nullable float[] saved) {
            if (saved != null) {
                cannonYaw = saved[0];
                cannonPitch = saved[1];
            } else if (contraption != null) {
                cannonYaw = contraption.yaw;
                cannonPitch = elevation();
            }
            prevCannonYaw = cannonYaw;
            prevCannonPitch = cannonPitch;
        }

        void invalidateEntityAimCache() {
            invalidateArcCache();
            entityAimCache = null;
            entityAimCacheMuzzle = null;
            entityAimCacheTarget = null;
            entityAimCacheRelVel = null;
            entityAimCacheAge = 0;
        }

        void invalidateCmdAimCache() {
            invalidateArcCache();
            cmdAimCache = null;
            cmdAimCacheMuzzle = null;
            cmdAimCacheTarget = null;
            cmdAimCacheAge = 0;
        }

        void invalidateAllCaches() {
            invalidateEntityAimCache();
            invalidateCmdAimCache();
        }

        void doRequestFire() {
            fireRequested = true;
            cancelRequested = false;
        }

        void doCancelFire() {
            fireRequested = false;
            cancelRequested = true;
        }

        Direction getContraptionDirection() {
            return contraption == null ? Direction.NORTH : contraption.getInitialOrientation();
        }

        Direction getMountFacing() {
            return mountFacing != null ? mountFacing : getContraptionDirection();
        }

        float getContraptionSign() {
            Direction d = getContraptionDirection();
            boolean flag = (d.getAxisDirection() == Direction.AxisDirection.POSITIVE)
                    == (d.getAxis() == Direction.Axis.X);
            return flag ? 1.0f : -1.0f;
        }
    }

    private final List<MountState> mounts = new ArrayList<>();
    // ponytail: measured from real shots and not saved, so the first shot after loading uses config values; persist in NBT if that matters
    private final Map<Direction, double[]> measuredBallistics = new EnumMap<>(Direction.class);
    private final Map<Direction, float[]> pendingMountAngles = new EnumMap<>(Direction.class);

    private boolean running = false;
    @Nullable private AssemblyException lastAssemblyException = null;
    private boolean prevAssemblyPowered = false;

    @Nullable private UUID     currentTargetUUID  = null;
    private boolean currentTargetOnSubLevel = false;

    private boolean currentTargetInside = false;
    @Nullable private UUID     ownContraptionUUID = null;
    @Nullable private BlockPos commanderPos       = null;
    @Nullable private BlockPos commanderTargetPos = null;

    @Nullable private UUID ownerCommanderUUID = null;

    private final TargetFilterData filterData = new TargetFilterData();

    private int scanTickCounter        = 0;
    private int transferTickCounter    = 0;
    private int confirmTicks           = 0;
    private int losGraceTicks          = 0;
    private int losCheckCounter        = 0;
    private int targetCheckCounter     = 0;
    private static final int TARGET_CHECK_INTERVAL = 5;
    @Nullable private SableCompat.SubLevelEntityEntry<LivingEntity> cachedSubLevelTarget = null;

    private static final double AIM_CACHE_POS_THRESHOLD_SQ  = 0.0004;
    private static final double AIM_CACHE_VEL_THRESHOLD_SQ  = 0.001;
    private static final int    AIM_CACHE_MAX_AGE            = 5;

    private static final int    POS_HISTORY_TICKS   = 6;
    private static final double TARGET_VEL_EMA_ALPHA = 0.35;
    @Nullable private UUID   velTrackUUID     = null;
    private final       Vec3[] posHistory       = new Vec3[POS_HISTORY_TICKS];
    private              int   posHistoryCount  = 0;
    private              int   posHistoryHead   = 0;
    private        Vec3    smoothedTargetVel = Vec3.ZERO;

    private Vec3 updateSmoothedTargetVelocity(Entity target, Vec3 worldPos) {
        UUID uuid = target.getUUID();
        if (!uuid.equals(velTrackUUID)) {
            velTrackUUID    = uuid;
            posHistoryCount = 0;
            posHistoryHead  = 0;
            posHistory[0]   = worldPos;
            posHistoryCount = 1;
            posHistoryHead  = 1 % POS_HISTORY_TICKS;
            smoothedTargetVel = target.getDeltaMovement();
            return smoothedTargetVel;
        }

        posHistory[posHistoryHead] = worldPos;
        posHistoryHead = (posHistoryHead + 1) % POS_HISTORY_TICKS;
        if (posHistoryCount < POS_HISTORY_TICKS) posHistoryCount++;

        Vec3 bufferVel;
        if (posHistoryCount < 2) {
            bufferVel = target.getDeltaMovement();
        } else {
            int oldestIdx = (posHistoryCount < POS_HISTORY_TICKS)
                    ? 0
                    : posHistoryHead;
            Vec3 oldest = posHistory[oldestIdx];
            int span = posHistoryCount - 1;
            bufferVel = worldPos.subtract(oldest).scale(1.0 / span);
        }

        smoothedTargetVel = new Vec3(
                smoothedTargetVel.x + (bufferVel.x - smoothedTargetVel.x) * TARGET_VEL_EMA_ALPHA,
                smoothedTargetVel.y + (bufferVel.y - smoothedTargetVel.y) * TARGET_VEL_EMA_ALPHA,
                smoothedTargetVel.z + (bufferVel.z - smoothedTargetVel.z) * TARGET_VEL_EMA_ALPHA);
        return smoothedTargetVel;
    }

    private static final int    CMD_AIM_CACHE_MAX_AGE          = 10;
    private static final double CMD_AIM_CACHE_POS_THRESHOLD_SQ = 0.0009;

    @Nullable private ServerSubLevel controllerSubLevel = null;
    private int subLevelCacheTimer = 0;

    private int  scanRadiusCache    = -1;

    private static final int SUBLEVEL_COMMANDER_CACHE_INTERVAL = 100;
    private List<SableCompat.SubLevelCommanderEntry> subLevelCommanderCache = new ArrayList<>();
    private int subLevelCommanderCacheTimer = 0;

    private final ItemStackHandler inventory = new ItemStackHandler(INVENTORY_SIZE) {
        @Override protected void onContentsChanged(int slot) { setChanged(); }
    };

    private ItemStack guardian = ItemStack.EMPTY;

    public boolean isFilled() {
        return getBlockState().getBlock() instanceof ControllerBlock cb && cb.isFilled();
    }

    public ItemStack getGuardian() {
        return guardian.isEmpty() ? new ItemStack(ModBlocks.GUARDIAN_BUCKET.get()) : guardian;
    }

    public void setGuardian(ItemStack stack) {
        guardian = stack;
        setChanged();
    }

    public void clearInventory() {
        for (int slot = 0; slot < inventory.getSlots(); slot++) inventory.setStackInSlot(slot, ItemStack.EMPTY);
    }

    public ControllerBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    private int getScanRadius() {
        if (scanRadiusCache >= 0) return scanRadiusCache;
        if (getBlockState().getBlock() instanceof ControllerBlock cb) {
            scanRadiusCache = cb.getScanRadius();
        } else {
            scanRadiusCache = ControllerBlock.TIER_RADII[0];
        }
        return scanRadiusCache;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, ControllerBlockEntity be) {
        be.tick(level, pos, state);
    }

    public static void clientTick(Level level, BlockPos pos, BlockState state, ControllerBlockEntity be) {
        for (MountState ms : be.mounts) {
            if (ms.contraption == null && ms.assembledFromPos != null) {
                AABB searchBox = new AABB(ms.assembledFromPos).inflate(1.5);
                for (PitchOrientedContraptionEntity poce : level.getEntitiesOfClass(PitchOrientedContraptionEntity.class, searchBox)) {
                    if (poce.getContraption() != null && ms.assembledFromPos.equals(poce.getContraption().anchor)) {
                        ms.contraption = poce;
                        break;
                    }
                }
            }
            be.applyRotation(ms);
        }
    }

    private void tick(Level level, BlockPos pos, BlockState state) {
        if (SableCompat.isAvailable() && level instanceof ServerLevel sl) {
            if (++subLevelCacheTimer >= SUBLEVEL_CACHE_INTERVAL) {
                subLevelCacheTimer = 0;
                controllerSubLevel = SableCompat.getSubLevelForBlock(sl, pos);
            }
        }

        boolean assemblyPowered = isFilled() && level.hasNeighborSignal(pos);
        if (assemblyPowered != prevAssemblyPowered) {
            prevAssemblyPowered = assemblyPowered;
            if (assemblyPowered) {
                assembleCannons(level, pos);
                if (ownerCommanderUUID != null) setActive(true);
            } else {
                disassembleAllCannons();
                if (ownerCommanderUUID == null) setActive(false);
            }
        }

        mounts.removeIf(ms -> {
            if (ms.contraption != null && !ms.contraption.isAlive()) {
                ms.contraption = null;
                return true;
            }
            return ms.contraption == null;
        });

        for (MountState ms : mounts) {
            ms.prevCannonYaw = ms.cannonYaw;
            ms.prevCannonPitch = ms.cannonPitch;
            applyRotation(ms);
        }

        if (++transferTickCounter >= TRANSFER_INTERVAL) {
            transferTickCounter = 0;
            for (MountState ms : mounts) {
                if (ms.contraption != null) tryTransferToCannon(level, ms);
            }
        }

        if (assemblyPowered && level instanceof ServerLevel scanSl) {
            for (MountState ms : mounts) {
                updateArcProfile(scanSl, ms);
            }
        }

        boolean armed = active && ownerCommanderUUID != null;
        if (CBCAutoTargetConfig.AIM_DEBUG.get() && level instanceof ServerLevel debugSl
                && level.getGameTime() % (AimDebug.INTERVAL * 4) == 0) {
            for (MountState ms : mounts) logArc(debugSl, ms, armed);
        }
        for (MountState ms : mounts) tickFire(level, ms, armed);

        if (!armed) return;
        if (mounts.isEmpty()) return;

        Vec3 tickWorldCenter = getControllerWorldPos();
        Vec3 tickMuzzlePos = tickWorldCenter;

        for (MountState ms : mounts) {
            if (ms.yawDirty)   tickYaw(ms);
            if (ms.pitchDirty) tickPitch(ms);

            if (level instanceof ServerLevel
                    && (ms.cannonYaw != ms.prevCannonYaw || ms.cannonPitch != ms.prevCannonPitch)) {
                level.sendBlockUpdated(pos, state, state, 3);
            }
        }

        ServerLevel sl = resolveServerLevel(level);
        if (sl == null) return;

        if (currentTargetUUID != null) {
            Entity e = resolveTargetEntity(sl, tickWorldCenter);

            int   r      = getScanRadius();
            ServerLevel main = mainLevel(level);

            boolean hardLost = e == null || !e.isAlive();
            if (!hardLost && ++targetCheckCounter >= TARGET_CHECK_INTERVAL) {
                targetCheckCounter = 0;
                hardLost = !filterData.isAllowed(e) || filterData.isNearAlly(e, e.level());
                if (!hardLost) currentTargetInside = !currentTargetOnSubLevel && SableCompat.isAvailable()
                        && SableCompat.isInsideSubLevel(sl, e);
            }
            boolean outOfRange = !hardLost && !currentTargetOnSubLevel &&
                    e.distanceToSqr(tickWorldCenter) > (double) r * r;

            if (hardLost) {
                dropEntityTarget(sl);
            } else if (outOfRange) {
                if (++losGraceTicks > LOS_GRACE_TICKS_MAX) dropEntityTarget(sl);
            } else {
                boolean arc = hasArcMount();
                if (!arc && (currentTargetOnSubLevel || currentTargetInside)) {
                    losGraceTicks = 0;
                } else if (++losCheckCounter >= LOS_CHECK_INTERVAL) {
                    losCheckCounter = 0;
                    ServerLevel losLevel = main != null ? main : sl;
                    boolean hasLos = arc
                            ? canEngage(losLevel, e, targetPoint(sl, e, tickWorldCenter),
                                    currentTargetOnSubLevel || currentTargetInside)
                            : checkAnyMountHasLos(e, tickWorldCenter, losLevel);
                    if (!hasLos) {
                        if (++losGraceTicks > LOS_GRACE_TICKS_MAX) dropEntityTarget(sl);
                    } else {
                        losGraceTicks = 0;
                    }
                }
            }
        }

        if (++scanTickCounter >= CBCAutoTargetConfig.SCAN_INTERVAL_TICKS.get()) {
            scanTickCounter = 0;
            Level scanLevel = (controllerSubLevel != null) ? controllerSubLevel.getLevel() : sl;
            UUID prev = currentTargetUUID;
            scanForTarget(level, sl, scanLevel, tickWorldCenter);
            if (currentTargetUUID != null && !currentTargetUUID.equals(prev)) {
                for (MountState ms : mounts) ms.alignedTicks = 0;
            }
        }

        if (currentTargetUUID != null && commanderTargetPos == null) {
            Entity e = resolveTargetEntity(sl, tickWorldCenter);
            if (e != null && e.isAlive()) {
                TargetSnapshot snap = computeTargetSnapshot(sl, e, tickWorldCenter);
                for (MountState ms : mounts) {
                    aimAndFireAtEntity(sl, e, ms, snap);
                }
            }
        }

        if (commanderTargetPos != null && currentTargetUUID == null) {
            for (MountState ms : mounts) {
                aimAndFireAtCommander(sl, ms);
            }
        }

    }

    @Nullable
    private Entity resolveTargetEntity(ServerLevel sl, Vec3 center) {
        Entity e = sl.getEntity(currentTargetUUID);
        if (e == null && controllerSubLevel != null)
            e = controllerSubLevel.getLevel().getEntity(currentTargetUUID);
        if (e != null || !currentTargetOnSubLevel || !SableCompat.isAvailable()) return e;
        var entry = subLevelTarget(sl, center);
        return entry == null ? null : entry.entity();
    }

    @Nullable
    private SableCompat.SubLevelEntityEntry<LivingEntity> subLevelTarget(ServerLevel level, Vec3 center) {
        var c = cachedSubLevelTarget;
        if (c != null && c.entity().isAlive() && !c.subLevel().isRemoved()
                && currentTargetUUID.equals(c.entity().getUUID())) return c;
        cachedSubLevelTarget = null;
        for (var entry : SableCompat.findLivingEntitiesInAllSubLevels(
                level, center, getScanRadius() * 2, LivingEntity.class,
                en -> en.getUUID().equals(currentTargetUUID))) {
            cachedSubLevelTarget = entry;
            break;
        }
        return cachedSubLevelTarget;
    }

    private void tickYaw(MountState ms) {
        double currentYaw = Mth.wrapDegrees(ms.contraption.yaw);
        double desiredYaw = Mth.wrapDegrees(ms.targetYaw);
        double diff       = Mth.wrapDegrees(desiredYaw - currentYaw);
        boolean snapped   = Math.abs(diff) <= YAW_DEADBAND_DEG;

        if (snapped) {
            ms.cannonYaw = (float) desiredYaw;
            ms.yawDirty = false;
        } else {
            double step = Math.min(Math.abs(diff), YAW_MAX_DEG_PER_TICK) * Math.signum(diff);
            ms.cannonYaw = (float) Mth.wrapDegrees(currentYaw + step);
        }
    }

    private void tickPitch(MountState ms) {
        float currentWorldPitch = ms.elevation();
        float diff              = ms.targetPitch - currentWorldPitch;
        boolean snapped         = Math.abs(diff) <= PITCH_DEADBAND_DEG;

        if (snapped) {
            ms.cannonPitch = ms.targetPitch;
            ms.pitchDirty = false;
        } else {
            float step = Math.min(Math.abs(diff), PITCH_MAX_DEG_PER_TICK) * Math.signum(diff);
            ms.cannonPitch = currentWorldPitch + step;
        }
    }

    private void tickFire(Level level, MountState ms, boolean armed) {
        ServerLevel sl = resolveServerLevel(level);
        if (sl == null) return;
        if (!(ms.contraption.getContraption() instanceof AbstractMountedCannonContraption cannon)) return;

        boolean cancel = !armed || ms.cancelRequested;
        boolean fire = !cancel && (ms.fireRequested || ms.broadcastFireRequested);
        ms.cancelRequested        = false;
        ms.fireRequested          = false;
        ms.broadcastFireRequested = false;

        boolean arcShot = fire && isArc(ms);
        if (arcShot && !barrelOnSolution(ms)) {
            fire = false;
            arcShot = false;
        }
        if (!fire) unlockPending(ms);

        if (fire) {
            ms.fireHold = MIN_FIRE_COOLDOWN + 1;
            cannon.onRedstoneUpdate(sl, ms.contraption, true, 15, this);
            if (arcShot) afterArcShot(ms);
        } else if (ms.fireHold > 0 && (cancel || ms.fireHold == 1)) {
            ms.fireHold = 0;
            cannon.onRedstoneUpdate(sl, ms.contraption, false, 0, this);
        } else if (ms.fireHold > 0) {
            ms.fireHold--;
        }
    }

    private void applyAim(MountState ms, float wantedYaw, float wantedPitch) {
        if (allowHorizontal) { ms.targetYaw = wantedYaw; ms.yawDirty = true; }
        if (allowVertical)   { ms.targetPitch = wantedPitch; ms.pitchDirty = true; }
    }

    private void requestFire(ServerLevel level, MountState ms) {
        ms.doRequestFire();
        ms.fireCooldown = MIN_FIRE_COOLDOWN;
        ms.alignedTicks = 0;
        broadcastFireToFrequencyPeers(level);
    }

    private void broadcastFireToFrequencyPeers(ServerLevel level) {
        if (fireFrequency <= 0) return;

        Vec3 myWorldPos = getControllerWorldPos();

        for (ControllerBlockEntity peer : getControllersInDimension(level.dimension())) {
            if (peer == this) continue;
            if (peer.fireFrequency != this.fireFrequency) continue;
            if (!peer.isActive()) continue;

            Vec3 peerWorldPos = peer.getControllerWorldPos();
            if (myWorldPos.distanceToSqr(peerWorldPos) > FIRE_FREQUENCY_RADIUS_SQ) continue;

            peer.receiveBroadcastFire();
        }
    }

    public void receiveBroadcastFire() {
        for (MountState ms : mounts) {
            if (!isArc(ms)) {
                ms.broadcastFireRequested = true;
            } else if (ms.alignedTicks >= REQUIRED_ALIGNED_TICKS && ms.arcAim != null
                    && isFree(ms, ms.arcKey) && isLoaded(ms)) {
                lock(ms, ms.arcKey, ms.arcAim.ticks());
                ms.broadcastFireRequested = true;
            }
        }
    }

    private void dropEntityTarget(ServerLevel level) {
        currentTargetUUID    = null;
        currentTargetInside  = false;
        currentTargetOnSubLevel = false;
        cachedSubLevelTarget = null;
        currentTargetInside = false;
        confirmTicks         = 0;
        losGraceTicks        = 0;
        for (MountState ms : mounts) {
            ms.doCancelFire();
            ms.alignedTicks = 0;
            ms.invalidateEntityAimCache();
            ms.hasPrevWantedAim = false;
        }
        velTrackUUID      = null;
        posHistoryCount   = 0;
        posHistoryHead    = 0;
        smoothedTargetVel = Vec3.ZERO;
    }

    private boolean checkAnyMountHasLos(Entity entity, Vec3 worldCenter, ServerLevel mainLevel) {
        if (mounts.isEmpty()) {
            Vec3 eye = worldCenter.add(0, 0.5, 0);
            return (controllerSubLevel != null)
                    ? LineOfSightUtil.hasLineOfSightToEntityFromSubLevel(controllerSubLevel, eye, entity)
                    : LineOfSightUtil.hasLineOfSightToEntity(mainLevel, eye, entity);
        }
        for (MountState ms : mounts) {
            if (mountHasLos(ms, entity, mainLevel)) return true;
        }
        return false;
    }

    private boolean mountHasLos(MountState ms, Entity entity, ServerLevel mainLevel) {
        Vec3 muzzle = computeRealMuzzlePos(ms);
        return (controllerSubLevel != null)
                ? LineOfSightUtil.hasLineOfSightToEntityFromSubLevel(controllerSubLevel, muzzle, entity)
                : LineOfSightUtil.hasLineOfSightToEntity(mainLevel, muzzle, entity);
    }

    private boolean isArc(MountState ms) {
        return indirectFire && ms.contraption != null
                && ms.contraption.getContraption() instanceof MountedBigCannonContraption big && !big.isDropMortar();
    }

    private boolean hasArcMount() {
        for (MountState ms : mounts) {
            if (isArc(ms)) return true;
        }
        return false;
    }

    private static Vec3 entityCenter(Vec3 feet, Entity entity) {
        return feet.add(0, entity.getBbHeight() * 0.5, 0);
    }

    private boolean canEngage(ServerLevel level, Entity entity, Vec3 point, boolean bypassLos) {
        for (MountState ms : mounts) {
            if (isArc(ms)) {
                if (solveArc(level, ms, point) != null) return true;
            } else if (bypassLos || mountHasLos(ms, entity, level)) {
                return true;
            }
        }
        return false;
    }

    private boolean isInArcReach(ServerLevel level, Vec3 point) {
        for (MountState ms : mounts) {
            if (!isArc(ms) || aimArc(level, ms, point) != null) return true;
        }
        return false;
    }

    private boolean isArcRejected(ServerLevel level, Object key) {
        Long until = arcRejected.get(key);
        if (until == null) return false;
        if (until > level.getGameTime()) return true;
        arcRejected.remove(key);
        return false;
    }

    private void rejectArc(ServerLevel level, Object key) {
        arcRejected.put(key, level.getGameTime() + ARC_REJECT_TICKS);
    }

    @Nullable
    private static StructureBlockInfo loadedBlock(MountedBigCannonContraption cannon, BlockPos pos) {
        if (!(cannon.presentBlockEntities.get(pos) instanceof IBigCannonBlockEntity cbe)) return null;
        StructureBlockInfo info = cbe.cannonBehavior().block();
        return info == null || info.state().isAir() ? null : info;
    }

    @Nullable
    private static Round loadedRound(MountedBigCannonContraption cannon) {
        Direction dir = cannon.initialOrientation();
        StructureBlockInfo charge = loadedBlock(cannon, cannon.getStartPos());
        StructureBlockInfo projectile = loadedBlock(cannon, cannon.getStartPos().relative(dir));
        if (charge == null || projectile == null) return null;
        if (!(charge.state().getBlock() instanceof BigCartridgeBlock cartridge)
                || !cartridge.canBeIgnited(charge, dir)) return null;
        if (!(projectile.state().getBlock() instanceof ProjectileBlock<?> projectileBlock)) return null;
        return new Round(cartridge, charge, projectileBlock, projectile);
    }

    private static boolean isLoaded(MountState ms) {
        if (!(ms.contraption.getContraption() instanceof MountedBigCannonContraption cannon)) return false;
        BlockPos breech = cannon.getStartPos().relative(cannon.initialOrientation().getOpposite());
        if (cannon.presentBlockEntities.get(breech) instanceof QuickfiringBreechBlockEntity qf
                && qf.getOpenProgress() > 0) return false;
        return loadedRound(cannon) != null;
    }

    private void updateArcProfile(ServerLevel level, MountState ms) {
        if (!(ms.contraption.getContraption() instanceof MountedBigCannonContraption cannon)
                || cannon.isDropMortar()) return;
        Round round = loadedRound(cannon);
        if (round == null || round.equals(ms.profileRound)) return;
        ms.profileRound = round;
        ms.profile = scanArcProfile(level, cannon, round);
        ms.invalidateArcCache();
    }

    @Nullable
    private ArcProfile scanArcProfile(ServerLevel level, MountedBigCannonContraption cannon, Round round) {
        Direction dir = cannon.initialOrientation();
        BlockPos muzzle = cannon.getStartPos();
        while (cannon.presentBlockEntities.get(muzzle.relative(dir)) instanceof IBigCannonBlockEntity) {
            muzzle = muzzle.relative(dir);
        }
        double barrel = muzzle.getX() * dir.getStepX() + muzzle.getY() * dir.getStepY()
                + muzzle.getZ() * dir.getStepZ();

        AbstractBigCannonProjectile projectile =
                round.projectileBlock().getProjectile(level, List.of(round.projectile()));
        if (projectile == null || projectile instanceof DisintegratingBigCannonProjectile) return null;

        double speed = round.cartridge().getChargePower(round.charge()) + projectile.addedChargePower();
        if (projectile instanceof MortarStoneProjectile) {
            float maxCharges = CBCMunitionPropertiesHandlers.MORTAR_STONE.getPropertiesOf(projectile).maxCharges();
            if (maxCharges >= 0 && speed > maxCharges) return null;
        }
        double gravity = projectile.getGravity();
        if (gravity >= 0) return null;

        var ballistics = ((AccessorCannonProjectile) projectile).cbcAutotarget$getBallisticProperties();
        if (ballistics.isQuadraticDrag()) {
            // ponytail: quadratic drag is unsupported; add step simulation if such a projectile appears
            if (!quadraticDragWarned) AimDebug.LOG.warn("Indirect fire does not support quadratic drag projectiles");
            quadraticDragWarned = true;
            return null;
        }
        double drag = ballistics.drag() * DimensionMunitionPropertiesHandler.getProperties(level).dragMultiplier();
        return new ArcProfile(barrel, speed, gravity, drag);
    }

    private void logArc(ServerLevel level, MountState ms, boolean armed) {
        Vec3 target = debugCandidate;
        if (currentTargetUUID != null) {
            Entity e = resolveTargetEntity(level, getControllerWorldPos());
            if (e != null) target = targetPoint(level, e, getControllerWorldPos());
        } else if (commanderTargetPos != null) {
            target = Vec3.atCenterOf(commanderTargetPos);
        }
        Vec3 pivot = arcPivot(ms);
        ArcAim aim = target != null && isArc(ms) ? aimArc(level, ms, target) : null;
        AimDebug.LOG.info("ARC t={} ctrl={} mount={} indirect={} arc={} armed={} locked={} profile={} loaded={}"
                        + " target={} dist={} wanted={} clear={} cannon={} barrelWorld={} alignedTicks={}",
                level.getGameTime(), worldPosition.toShortString(), ms.getMountFacing(), indirectFire, isArc(ms),
                armed, currentTargetUUID != null || commanderTargetPos != null, ms.profile, isLoaded(ms),
                target == null ? null : AimDebug.vec(target),
                target == null ? null : AimDebug.num(Math.hypot(target.x - pivot.x, target.z - pivot.z)),
                aim == null ? null : AimDebug.angles(aim.yaw(), aim.pitch()),
                aim != null && isArcClear(level, ms.profile, aim, target),
                AimDebug.angles(ms.contraption.yaw, ms.elevation()), AimDebug.angles(worldBarrel(ms)), ms.alignedTicks);
    }

    private Vec3 arcPivot(MountState ms) {
        Vec3 pivot = ms.contraption.toGlobalVector(Vec3.atCenterOf(BlockPos.ZERO), 0);
        return controllerSubLevel != null ? SableCompat.toWorldPos(controllerSubLevel, pivot) : pivot;
    }

    @Nullable
    private float[] arcLocalAim(MountState ms, double worldYaw, double worldPitch) {
        float[] local = ShipAimSolver.toLocalAim(worldYaw, worldPitch, controllerSubLevel);
        if (clampYawToMountFacing(ms, local[0]).unreachable()) return null;
        float upper = ms.getMountFacing() == Direction.DOWN ? VERTICAL_MOUNT_CLEARANCE : ARC_MAX_ELEVATION;
        if (local[1] > upper || local[1] < -worldMaxDepression(ms, ms.getContraptionSign())) return null;
        return local;
    }

    @Nullable
    private ArcAim aimArc(ServerLevel level, MountState ms, Vec3 target) {
        ArcProfile p = ms.profile;
        if (p == null) return null;
        Vec3 pivot = arcPivot(ms);
        if (Math.hypot(target.x - pivot.x, target.z - pivot.z) < ARC_MIN_DISTANCE) return null;

        Vec3 platform = Vec3.ZERO;
        if (controllerSubLevel != null && SableCompat.isAvailable()
                && CBCConfigs.server().compat.sableProjectilesInheritPhysicsObjectVelocity.get()) {
            Vec3 muzzlePlot = ms.contraption.toGlobalVector(Vec3.atCenterOf(BlockPos.ZERO).add(
                    Vec3.atLowerCornerOf(ms.contraption.getInitialOrientation().getNormal()).scale(p.barrel())), 0);
            platform = SableCompat.getVelocityAt(level, muzzlePlot);
        }

        Vec3 point = target;
        ArcSolver.Solution solution = null;
        double dx = 0, dz = 0, distance = 0;
        for (int i = 0; i < 4; i++) {
            dx = point.x - pivot.x;
            dz = point.z - pivot.z;
            distance = Math.hypot(dx, dz);
            solution = ArcSolver.solve(distance, point.y - pivot.y, p.barrel(), p.speed(), p.gravity(), p.drag());
            if (solution == null) return null;
            if (platform.equals(Vec3.ZERO)) break;
            point = target.subtract(platform.scale(ArcSolver.drift(solution.ticks(), p.drag())));
        }

        double yaw = Math.toDegrees(Math.atan2(-dx, dz));
        double pitch = Math.toDegrees(solution.pitch());
        if (arcLocalAim(ms, yaw, pitch) == null) return null;
        Vec3 heading = new Vec3(dx / distance, 0, dz / distance);
        Vec3 muzzle = pivot.add(heading.scale(p.barrel() * Math.cos(solution.pitch())))
                .add(0, p.barrel() * Math.sin(solution.pitch()), 0);
        return new ArcAim(yaw, pitch, solution.ticks(), distance, muzzle, heading, platform);
    }

    @Nullable
    private ArcAim solveArc(ServerLevel level, MountState ms, Vec3 target) {
        ArcAim aim = aimArc(level, ms, target);
        return aim != null && isArcClear(level, ms.profile, aim, target) ? aim : null;
    }

    private boolean isArcClear(ServerLevel level, ArcProfile p, ArcAim aim, Vec3 target) {
        double pitch = Math.toRadians(aim.pitch());
        Vec3 from = aim.muzzle();
        for (double t = ARC_STEP_TICKS; ; t += ARC_STEP_TICKS) {
            double tick = Math.min(t, aim.ticks());
            Vec3 to = aim.muzzle()
                    .add(aim.heading().scale(ArcSolver.horizontalAt(tick, pitch, p.speed(), p.drag())))
                    .add(0, ArcSolver.heightAt(tick, pitch, p.speed(), p.gravity(), p.drag()), 0)
                    .add(aim.platformVelocity().scale(ArcSolver.drift(tick, p.drag())));
            // ponytail: unloaded chunks count as free so the check never loads them
            if (Math.min(from.y, to.y) < level.getMaxBuildHeight() && isAreaLoaded(level, from, to)) {
                HitResult hit = LineOfSightUtil.clip(level, from, to);
                if (hit.getType() != HitResult.Type.MISS) return hit.getLocation().distanceToSqr(target) <= 4.0;
            }
            if (tick >= aim.ticks()) return true;
            from = to;
        }
    }

    private static boolean isAreaLoaded(ServerLevel level, Vec3 a, Vec3 b) {
        for (int x = Mth.floor(Math.min(a.x, b.x)) >> 4; x <= Mth.floor(Math.max(a.x, b.x)) >> 4; x++) {
            for (int z = Mth.floor(Math.min(a.z, b.z)) >> 4; z <= Mth.floor(Math.max(a.z, b.z)) >> 4; z++) {
                if (!level.hasChunk(x, z)) return false;
            }
        }
        return true;
    }

    private boolean isFree(MountState ms, @Nullable Object key) {
        return key != null && ms.busyUntil.getOrDefault(key, 0L) <= level.getGameTime();
    }

    private void lock(MountState ms, Object key, double flightTicks) {
        long now = level.getGameTime();
        ms.busyUntil.values().removeIf(until -> until <= now);
        ms.busyUntil.put(key, now + 1 + (long) Math.ceil(flightTicks) + 10);
        ms.pendingKey = key;
    }

    private static void unlockPending(MountState ms) {
        if (ms.pendingKey != null) ms.busyUntil.remove(ms.pendingKey);
        ms.pendingKey = null;
    }

    private boolean barrelOnSolution(MountState ms) {
        ArcAim aim = ms.arcAim;
        if (aim == null || !isLoaded(ms)) return false;
        Vec3 wanted = Vec3.directionFromRotation((float) -aim.pitch(), (float) aim.yaw()).normalize();
        double error = Math.toDegrees(Math.acos(Mth.clamp(worldBarrel(ms).dot(wanted), -1.0, 1.0)));
        return error <= Math.hypot(ARC_PITCH_TOLERANCE, ms.yawTolerance) + 0.05;
    }

    private void afterArcShot(MountState shooter) {
        if (isLoaded(shooter)) unlockPending(shooter);
        shooter.pendingKey = null;
        if (controllerSubLevel == null) return;
        for (MountState ms : mounts) {
            ms.alignedTicks = 0;
            ms.invalidateAllCaches();
            ms.hasPrevWantedAim = false;
        }
    }

    private void aimAndFireArc(ServerLevel level, MountState ms, Object key, Vec3 target) {
        Vec3 pivot = arcPivot(ms);
        double distSq = Math.max(pivot.distanceToSqr(target), 1.0);
        if (!key.equals(ms.arcKey) || ++ms.arcAge >= AIM_CACHE_MAX_AGE
                || pivot.distanceToSqr(ms.arcPivot) / distSq > AIM_CACHE_POS_THRESHOLD_SQ
                || target.distanceToSqr(ms.arcTarget) / distSq > AIM_CACHE_POS_THRESHOLD_SQ) {
            ms.arcAim = solveArc(level, ms, target);
            ms.arcKey = key;
            ms.arcPivot = pivot;
            ms.arcTarget = target;
            ms.arcAge = 0;
        }

        if (ms.fireCooldown > 0) ms.fireCooldown--;
        ArcAim aim = ms.arcAim;
        float[] local = aim == null ? null : arcLocalAim(ms, aim.yaw(), aim.pitch());
        if (local == null) {
            ms.doCancelFire();
            ms.alignedTicks = 0;
            return;
        }
        applyAim(ms, local[0], local[1]);

        ms.yawTolerance = Mth.clamp(Math.toDegrees(Math.atan(0.5 / aim.distance())), ARC_PITCH_TOLERANCE, 1.0);
        boolean aligned = Math.abs(angleDiff(local[0], ms.contraption.yaw)) <= ms.yawTolerance
                && Math.abs(local[1] - ms.elevation()) <= ARC_PITCH_TOLERANCE;
        if (!aligned) {
            ms.alignedTicks = 0;
            ms.doCancelFire();
            ms.fireCooldown = 0;
            return;
        }

        if (++ms.alignedTicks >= REQUIRED_ALIGNED_TICKS && ms.fireCooldown == 0
                && (currentTargetUUID == null || confirmTicks >= 1) && isFree(ms, key) && isLoaded(ms)) {
            lock(ms, key, aim.ticks());
            requestFire(level, ms);
        }
    }

    private void scanForTarget(Level level, ServerLevel mainLevel, Level scanLevel, Vec3 worldCenter) {
        int  radius      = getScanRadius();
        UUID prevUUID    = currentTargetUUID;

        AABB worldBox = new AABB(
                worldCenter.x - radius, worldCenter.y - radius, worldCenter.z - radius,
                worldCenter.x + radius, worldCenter.y + radius, worldCenter.z + radius);

        List<LivingEntity> allInBox = mainLevel.getEntitiesOfClass(LivingEntity.class, worldBox, e -> e.isAlive());
        List<Entity> candidates = new ArrayList<>();
        for (LivingEntity e : allInBox) {
            if (filterData.isAllowed(e)) candidates.add(e);
        }

        List<SableCompat.SubLevelEntityEntry<LivingEntity>> subLevelCandidates = new ArrayList<>();
        if (SableCompat.isAvailable()) {
            subLevelCandidates = SableCompat.findLivingEntitiesInAllSubLevels(
                    mainLevel, worldCenter, radius, LivingEntity.class,
                    e -> filterData.isAllowed(e));
        }

        Comparator<Entity> byThreatThenDistance = Comparator
                .comparingInt((Entity e) -> filterData.isPriorityThreat(e) ? 0 : 1)
                .thenComparingDouble(e -> e.distanceToSqr(worldCenter));

        candidates.sort(byThreatThenDistance);

        int maxChecks = CBCAutoTargetConfig.MAX_RAYCAST_CANDIDATES.get();

        Entity chosen = null;
        boolean chosenOnSubLevel = false;
        boolean arc = hasArcMount();
        int checked = 0;
        debugCandidate = null;
        for (Entity candidate : candidates) {
            if (checked >= maxChecks) break;
            if (filterData.isNearAlly(candidate, candidate.level())) continue;
            boolean inside = SableCompat.isAvailable() && SableCompat.isInsideSubLevel(mainLevel, candidate);
            Vec3 point = entityCenter(candidate.position(), candidate);
            if (debugCandidate == null) debugCandidate = point;
            if (arc && (isArcRejected(mainLevel, candidate.getUUID()) || !isInArcReach(mainLevel, point))) continue;
            checked++;
            boolean los = arc
                    ? canEngage(mainLevel, candidate, point, inside)
                    : inside || checkAnyMountHasLos(candidate, worldCenter, mainLevel);
            if (los) { chosen = candidate; break; }
            if (arc) rejectArc(mainLevel, candidate.getUUID());
        }

        if (chosen == null && !subLevelCandidates.isEmpty()) {
            subLevelCandidates.sort(Comparator
                    .comparingInt((SableCompat.SubLevelEntityEntry<LivingEntity> e) ->
                            filterData.isPriorityThreat(e.entity()) ? 0 : 1)
                    .thenComparingDouble(e -> e.worldPos().distanceToSqr(worldCenter)));
            for (var entry : subLevelCandidates) {
                LivingEntity candidate = entry.entity();
                if (filterData.isNearAlly(candidate, candidate.level())) continue;
                if (arc) {
                    if (checked >= maxChecks) break;
                    Vec3 point = entityCenter(entry.worldPos(), candidate);
                    if (isArcRejected(mainLevel, candidate.getUUID()) || !isInArcReach(mainLevel, point)) continue;
                    checked++;
                    if (!canEngage(mainLevel, candidate, point, true)) {
                        rejectArc(mainLevel, candidate.getUUID());
                        continue;
                    }
                }
                chosen = candidate;
                chosenOnSubLevel = true;
                break;
            }
        }

        if (chosen != null) {
            if (chosen.getUUID().equals(currentTargetUUID)) {
                confirmTicks = Math.min(confirmTicks + 1, 3);
            } else {
                currentTargetUUID = chosen.getUUID();
                currentTargetOnSubLevel = chosenOnSubLevel;
                currentTargetInside = !chosenOnSubLevel && SableCompat.isAvailable()
                        && SableCompat.isInsideSubLevel(mainLevel, chosen);
                confirmTicks  = 1;
                for (MountState ms : mounts) ms.alignedTicks = 0;
                losGraceTicks = 0;
            }
            commanderTargetPos = null;
            return;
        }

        if (prevUUID != null) {
            Entity prevEntity = mainLevel.getEntity(prevUUID);
            if (prevEntity == null && controllerSubLevel != null)
                prevEntity = controllerSubLevel.getLevel().getEntity(prevUUID);
            if (prevEntity == null && currentTargetOnSubLevel && SableCompat.isAvailable()) {
                outer:
                for (var entry : SableCompat.findLivingEntitiesInAllSubLevels(
                        mainLevel, worldCenter, radius * 2, LivingEntity.class, e -> e.getUUID().equals(prevUUID))) {
                    prevEntity = entry.entity();
                    break outer;
                }
            }

            boolean hardLost = prevEntity == null || !prevEntity.isAlive()
                    || !filterData.isAllowed(prevEntity)
                    || filterData.isNearAlly(prevEntity, prevEntity.level());

            if (!hardLost && ++losGraceTicks <= LOS_GRACE_TICKS_MAX) {
                return;
            }
        }

        currentTargetUUID = null;
        confirmTicks      = 0;
        losGraceTicks     = 0;
        for (MountState ms : mounts) {
            ms.doCancelFire();
            ms.alignedTicks = 0;
            ms.hasPrevWantedAim = false;
        }
        velTrackUUID      = null;
        posHistoryCount   = 0;
        posHistoryHead    = 0;
        smoothedTargetVel = Vec3.ZERO;
        scanForCommanderTargets(scanLevel, mainLevel, worldCenter);
    }

    private void scanForCommanderTargets(Level scanLevel, ServerLevel mainLevel, Vec3 worldCenter) {
        if (!filterData.isEnabled(TargetCategory.ENEMY_COMMANDERS)) {
            commanderTargetPos = null;
            return;
        }

        int  radius      = getScanRadius();

        String myKey = "";
        if (commanderPos != null) {
            BlockEntity be = scanLevel.getBlockEntity(commanderPos);
            if (!(be instanceof CommanderBlockEntity) && controllerSubLevel != null)
                be = mainLevel.getBlockEntity(commanderPos);
            if (be instanceof CommanderBlockEntity myCmd) myKey = myCmd.getAllianceKey();
        }
        final String finalMyKey = myKey;

        java.util.LinkedHashMap<BlockPos, CommanderBlockEntity> seen = new java.util.LinkedHashMap<>();
        for (CommanderBlockEntity.CommanderHit hit :
                CommanderBlockEntity.findCommandersInRadius(scanLevel, worldPosition, worldCenter, radius, controllerSubLevel))
            seen.put(BlockPos.containing(hit.worldPos), hit.commander);

        if (controllerSubLevel != null) {
            BlockPos worldOriginBlock = BlockPos.containing(worldCenter);
            for (CommanderBlockEntity.CommanderHit hit :
                    CommanderBlockEntity.findCommandersInRadius(mainLevel, worldOriginBlock, worldCenter, radius, null))
                seen.putIfAbsent(BlockPos.containing(hit.worldPos), hit.commander);
        }

        if (SableCompat.isAvailable()) {
            for (SableCompat.SubLevelCommanderEntry entry : SableCompat.findCommandersInAllSubLevels(mainLevel, worldCenter, radius)) {
                if (entry.subLevel() == controllerSubLevel) continue;
                seen.putIfAbsent(BlockPos.containing(entry.worldPos()), entry.commander());
            }
        }

        seen.values().removeIf(cmd -> {
            if (cmd.getBlockPos().equals(commanderPos)) return true;
            return !filterData.isCommanderHostile(finalMyKey, cmd.getAllianceKey());
        });

        if (seen.isEmpty()) { commanderTargetPos = null; return; }

        Comparator<Map.Entry<BlockPos, CommanderBlockEntity>> byDistance =
                Comparator.comparingDouble(e -> e.getKey().getCenter().distanceToSqr(worldCenter));
        BlockPos chosen = null;
        if (!hasArcMount()) {
            chosen = Collections.min(seen.entrySet(), byDistance).getKey();
        } else {
            List<Map.Entry<BlockPos, CommanderBlockEntity>> ordered = new ArrayList<>(seen.entrySet());
            ordered.sort(byDistance);
            debugCandidate = ordered.get(0).getValue().getWorldPos();
            int checked = 0;
            for (var entry : ordered) {
                if (checked >= CBCAutoTargetConfig.MAX_RAYCAST_CANDIDATES.get()) break;
                CommanderBlockEntity cmd = entry.getValue();
                if (isArcRejected(mainLevel, cmd.getBlockPos()) || !isInArcReach(mainLevel, cmd.getWorldPos())) continue;
                checked++;
                if (canEngageCommander(mainLevel, cmd)) {
                    chosen = entry.getKey();
                    break;
                }
                rejectArc(mainLevel, cmd.getBlockPos());
            }
        }

        if (chosen != null && !chosen.equals(commanderTargetPos)) {
            for (MountState ms : mounts) ms.invalidateCmdAimCache();
        }
        commanderTargetPos = chosen;
    }

    private boolean canEngageCommander(ServerLevel level, CommanderBlockEntity cmd) {
        Vec3 point = cmd.getWorldPos();
        for (MountState ms : mounts) {
            if (isArc(ms)) {
                if (solveArc(level, ms, point) != null) return true;
            } else if (hasCommanderLos(level, computeRealMuzzlePos(ms), cmd)) {
                return true;
            }
        }
        return false;
    }

    private boolean hasCommanderLos(ServerLevel level, Vec3 muzzle, CommanderBlockEntity cmd) {
        ServerSubLevel targetSub = cmd.getCommanderSubLevel();
        if (targetSub != null && targetSub != controllerSubLevel) return true;
        return controllerSubLevel != null
                ? LineOfSightUtil.hasLineOfSightToBlockFromSubLevel(
                        controllerSubLevel, muzzle, cmd.getWorldPos(), cmd.getBlockPos())
                : LineOfSightUtil.hasLineOfSightToBlock(level, muzzle, cmd.getWorldPos(), cmd.getBlockPos());
    }

    private Vec3 targetPoint(ServerLevel level, Entity target, Vec3 approxMuzzle) {
        Vec3 feet = target.position();
        if (currentTargetOnSubLevel && SableCompat.isAvailable()) {
            ServerLevel ml = mainLevel(level);
            var entry = ml == null ? null : subLevelTarget(ml, approxMuzzle);
            if (entry != null) feet = SableCompat.toWorldPos(entry.subLevel(), entry.entity().position());
        }
        return entityCenter(feet, target);
    }

    private record TargetSnapshot(Vec3 targetPos, Vec3 relVel) {}

    private TargetSnapshot computeTargetSnapshot(ServerLevel level, Entity target, Vec3 approxMuzzle) {
        Vec3 targetPos = targetPoint(level, target, approxMuzzle);

        Vec3 platVel = getPlatformVelocity();
        Vec3 targetVel;
        if (currentTargetOnSubLevel && SableCompat.isAvailable()) {
            Vec3 rawLocalVel = target.getDeltaMovement();
            targetVel = rawLocalVel;
            ServerLevel ml = mainLevel(level);
            var _entry = ml == null ? null : subLevelTarget(ml, approxMuzzle);
            if (_entry != null) {
                Vec3 shipVel = SableCompat.getShipVelocity(_entry.subLevel());
                Vec3 wVel    = SableCompat.toWorldVelocity(_entry.subLevel(), rawLocalVel);
                targetVel = wVel.add(shipVel);
            }
        } else {
            targetVel = updateSmoothedTargetVelocity(target, targetPos);
        }
        Vec3 relVel = new Vec3(
                targetVel.x - platVel.x,
                targetVel.y - platVel.y,
                targetVel.z - platVel.z);
        return new TargetSnapshot(targetPos, relVel);
    }

    private void aimAndFireAtEntity(ServerLevel level, Entity target, MountState ms,
                                    TargetSnapshot snap) {
        PitchOrientedContraptionEntity c = ms.contraption;
        if (!(c.getContraption() instanceof AbstractMountedCannonContraption)) return;
        ownContraptionUUID = c.getUUID();
        if (isArc(ms)) {
            aimAndFireArc(level, ms, target.getUUID(), snap.targetPos());
            return;
        }

        Vec3 muzzle    = computeRealMuzzlePos(ms);
        Vec3 targetPos = snap.targetPos();
        Vec3 relVel    = snap.relVel();
        Vec3 muzzleWorldPos = muzzle;

        double distSqToTargetE = Math.max(muzzle.distanceToSqr(targetPos), 1.0);
        boolean needRecalc = ms.entityAimCache == null
                || ++ms.entityAimCacheAge >= AIM_CACHE_MAX_AGE
                || muzzle.distanceToSqr(ms.entityAimCacheMuzzle) / distSqToTargetE > AIM_CACHE_POS_THRESHOLD_SQ
                || targetPos.distanceToSqr(ms.entityAimCacheTarget) / distSqToTargetE > AIM_CACHE_POS_THRESHOLD_SQ
                || relVel.subtract(ms.entityAimCacheRelVel).lengthSqr() > AIM_CACHE_VEL_THRESHOLD_SQ;

        float sgn          = ms.getContraptionSign();
        float currentPitch = ms.elevation();

        if (needRecalc) {
            double traverseTicks = estimateTraverseTicks(ms.contraption.yaw, currentPitch,
                    ms.prevWantedYaw, ms.prevWantedPitch, ms.hasPrevWantedAim);
            Vec3 traverseAdjustedTarget = traverseTicks > 0.0
                    ? targetPos.add(relVel.scale(traverseTicks))
                    : targetPos;
            double[] b = ballistics(ms);
            float depLimit = worldMaxDepression(ms, sgn);
            float eleLimit = worldMaxElevation(ms, sgn);
            ms.entityAimCache       = BallisticSolver.solve(muzzle, traverseAdjustedTarget, relVel,
                    b[0], b[1], b[2],
                    false, depLimit, eleLimit);
            ms.entityAimCacheMuzzle = muzzle;
            ms.entityAimCacheTarget = targetPos;
            ms.entityAimCacheRelVel = relVel;
            ms.entityAimCacheAge    = 0;
        }
        double[] aim = ms.entityAimCache;

        float[] local       = ShipAimSolver.toLocalAim(aim[0], aim[1], controllerSubLevel);
        YawClampResult yawClamp = clampYawToMountFacing(ms, local[0]);
        float   wantedYaw   = yawClamp.clampedYaw();
        float   wantedPitch = local[1];

        applyAim(ms, wantedYaw, wantedPitch);

        double yawTolExtra = 0, pitchTolExtra = 0;
        if (ms.hasPrevWantedAim) {
            double yawRate   = Math.abs(angleDiff(wantedYaw, ms.prevWantedYaw));
            double pitchRate = Math.abs(wantedPitch - ms.prevWantedPitch);
            yawTolExtra   = Math.min(yawRate   * AIM_RATE_TOLERANCE_GAIN, AIM_RATE_TOLERANCE_MAX);
            pitchTolExtra = Math.min(pitchRate * AIM_RATE_TOLERANCE_GAIN, AIM_RATE_TOLERANCE_MAX);
        }
        ms.prevWantedYaw   = wantedYaw;
        ms.prevWantedPitch = wantedPitch;
        ms.hasPrevWantedAim = true;

        boolean yawOk   = !allowHorizontal
                || (!yawClamp.unreachable()
                && Math.abs(angleDiff(wantedYaw, ms.contraption.yaw)) < BallisticSolver.YAW_TOLERANCE + yawTolExtra);
        boolean pitchOk = !allowVertical
                || Math.abs(wantedPitch - currentPitch) < BallisticSolver.PITCH_TOLERANCE + pitchTolExtra;
        logAim("entity " + target.getName().getString(), ms, muzzle, targetPos, relVel, aim, wantedYaw, wantedPitch, yawOk && pitchOk);

        if (ms.fireCooldown > 0) ms.fireCooldown--;
        ms.alignedTicks = (yawOk && pitchOk) ? ms.alignedTicks + 1 : 0;
        if (!(yawOk && pitchOk)) {
            ms.doCancelFire();
            ms.fireCooldown = 0;
        }

        if (yawOk && pitchOk && ms.alignedTicks >= REQUIRED_ALIGNED_TICKS
                && ms.fireCooldown == 0 && confirmTicks >= 1) {
            Entity check = level.getEntity(currentTargetUUID);
            if (check == null && currentTargetOnSubLevel && SableCompat.isAvailable()) {
                ServerLevel ml = mainLevel(level);
                var entry = ml == null ? null : subLevelTarget(ml, muzzleWorldPos);
                if (entry != null) check = entry.entity();
            }
            boolean fireLos;
            if (currentTargetOnSubLevel || currentTargetInside) {
                fireLos = check != null;
            } else {
                ServerLevel ml = mainLevel(level);
                fireLos = (check != null) && ((controllerSubLevel != null)
                        ? LineOfSightUtil.hasLineOfSightToEntityFromSubLevel(controllerSubLevel, muzzleWorldPos, check)
                        : LineOfSightUtil.hasLineOfSightToEntity(ml, muzzleWorldPos, check));
            }
            if (check == null || !check.isAlive()) {
                dropEntityTarget(level);
                return;
            }
            if (!fireLos) {
                ms.alignedTicks = 0;
                return;
            }
            requestFire(level, ms);
        }
    }


    private void aimAndFireAtCommander(ServerLevel level, MountState ms) {
        if (commanderTargetPos == null) return;

        Level scanLevel = (controllerSubLevel != null) ? controllerSubLevel.getLevel() : level;

        BlockEntity be = level.getBlockEntity(commanderTargetPos);
        if (!(be instanceof CommanderBlockEntity) && controllerSubLevel != null)
            be = scanLevel.getBlockEntity(commanderTargetPos);
        if (!(be instanceof CommanderBlockEntity) && SableCompat.isAvailable()) {
            Vec3 worldPos = Vec3.atCenterOf(commanderTargetPos);
            int fallbackRadius = 12;
            var candidates = SableCompat.findCommandersInAllSubLevels(level, worldPos, fallbackRadius);
            SableCompat.SubLevelCommanderEntry closest = null;
            double closestDistSq = Double.MAX_VALUE;
            for (SableCompat.SubLevelCommanderEntry entry : candidates) {
                double d = entry.worldPos().distanceToSqr(worldPos);
                if (d < closestDistSq) { closestDistSq = d; closest = entry; }
            }
            if (closest != null) {
                be = closest.commander();
                commanderTargetPos = BlockPos.containing(closest.worldPos());
            }
        }
        if (!(be instanceof CommanderBlockEntity targetCmd)) {
            commanderTargetPos = null; return;
        }

        String myKey = "";
        if (commanderPos != null) {
            BlockEntity myBe = scanLevel.getBlockEntity(commanderPos);
            if (!(myBe instanceof CommanderBlockEntity) && controllerSubLevel != null)
                myBe = level.getBlockEntity(commanderPos);
            if (myBe instanceof CommanderBlockEntity myCmd) myKey = myCmd.getAllianceKey();
        }
        if (!filterData.isCommanderHostile(myKey, targetCmd.getAllianceKey())) {
            commanderTargetPos = null; return;
        }

        PitchOrientedContraptionEntity c = ms.contraption;
        if (!(c.getContraption() instanceof AbstractMountedCannonContraption)) return;
        ownContraptionUUID = c.getUUID();
        if (isArc(ms)) {
            aimAndFireArc(level, ms, targetCmd.getBlockPos(), targetCmd.getWorldPos());
            return;
        }

        Vec3 muzzle    = computeRealMuzzlePos(ms);
        Vec3 targetPos = targetCmd.getWorldPos();
        Vec3 platVel   = getPlatformVelocity();
        Vec3 relVel    = Vec3.ZERO.subtract(platVel);

        boolean needRecalc = ms.cmdAimCache == null
                || ++ms.cmdAimCacheAge >= CMD_AIM_CACHE_MAX_AGE
                || muzzle.distanceToSqr(ms.cmdAimCacheMuzzle) / Math.max(muzzle.distanceToSqr(targetPos), 1.0) > CMD_AIM_CACHE_POS_THRESHOLD_SQ
                || targetPos.distanceToSqr(ms.cmdAimCacheTarget) / Math.max(muzzle.distanceToSqr(targetPos), 1.0) > CMD_AIM_CACHE_POS_THRESHOLD_SQ;

        if (needRecalc) {
            float sgnC = ms.getContraptionSign();
            double[] b = ballistics(ms);
            ms.cmdAimCache       = BallisticSolver.solve(muzzle, targetPos, relVel,
                    b[0], b[1], b[2],
                    false, worldMaxDepression(ms, sgnC), worldMaxElevation(ms, sgnC));
            ms.cmdAimCacheMuzzle = muzzle;
            ms.cmdAimCacheTarget = targetPos;
            ms.cmdAimCacheAge    = 0;
        }
        double[] aim = ms.cmdAimCache;

        float[] local       = ShipAimSolver.toLocalAim(aim[0], aim[1], controllerSubLevel);
        YawClampResult yawClamp = clampYawToMountFacing(ms, local[0]);
        float   wantedYaw   = yawClamp.clampedYaw();
        float   wantedPitch = local[1];

        applyAim(ms, wantedYaw, wantedPitch);

        float   sgn          = ms.getContraptionSign();
        float   currentPitch = ms.elevation();
        boolean yawOk   = !allowHorizontal
                || (!yawClamp.unreachable()
                && Math.abs(angleDiff(wantedYaw, ms.contraption.yaw)) < BallisticSolver.YAW_TOLERANCE);
        boolean pitchOk = !allowVertical
                || Math.abs(wantedPitch - currentPitch) < BallisticSolver.PITCH_TOLERANCE;
        logAim("commander", ms, muzzle, targetPos, relVel, aim, wantedYaw, wantedPitch, yawOk && pitchOk);

        boolean commanderLos = hasCommanderLos(level, muzzle, targetCmd);
        if (!commanderLos) {
            ms.alignedTicks = 0;
            return;
        }

        if (ms.fireCooldown > 0) ms.fireCooldown--;
        ms.alignedTicks = (yawOk && pitchOk) ? ms.alignedTicks + 1 : 0;
        if (!(yawOk && pitchOk)) {
            ms.doCancelFire();
            ms.fireCooldown = 0;
        }

        if (yawOk && pitchOk && ms.alignedTicks >= REQUIRED_ALIGNED_TICKS && ms.fireCooldown == 0) {
            requestFire(level, ms);
        }
    }

    private double[] ballistics(MountState ms) {
        double[] measured = measuredBallistics.get(ms.getMountFacing());
        return measured != null ? measured : new double[]{
                CBCAutoTargetConfig.MUZZLE_SPEED_BLOCKS_PER_TICK.get(),
                CBCAutoTargetConfig.DEFAULT_GRAVITY.get(),
                CBCAutoTargetConfig.DEFAULT_DRAG.get()};
    }

    public static void recordShot(net.minecraft.resources.ResourceKey<Level> dimension,
                                  Vec3 spawnPos, Vec3 velocity, double gravity, double drag) {
        Vec3 heading = velocity.normalize();
        ControllerBlockEntity owner = null;
        MountState shooter = null;
        double closest = SHOT_MATCH_MAX_OFFSET;
        for (ControllerBlockEntity controller : getControllersInDimension(dimension)) {
            for (MountState ms : controller.mounts) {
                if (ms.contraption == null) continue;
                Vec3 barrel = controller.worldBarrel(ms);
                Vec3 offset = spawnPos.subtract(controller.computeRealMuzzlePos(ms));
                double along = offset.dot(barrel);
                double aside = offset.subtract(barrel.scale(along)).length();
                if (heading.dot(barrel) < SHOT_MATCH_MIN_COS || Math.abs(along) > SHOT_MATCH_MAX_LENGTH
                        || aside >= closest) continue;
                closest = aside;
                owner = controller;
                shooter = ms;
            }
        }
        if (owner != null) owner.storeShot(shooter, velocity, gravity, drag);
    }

    private void storeShot(MountState ms, Vec3 velocity, double gravity, double drag) {
        double speed = velocity.length();
        double[] old = measuredBallistics.get(ms.getMountFacing());
        if (old != null && Math.abs(speed - old[0]) < old[0] * 0.15) speed = old[0] * 0.7 + speed * 0.3;
        measuredBallistics.put(ms.getMountFacing(), new double[]{speed, gravity, drag});
        if (CBCAutoTargetConfig.AIM_DEBUG.get()) {
            AimDebug.LOG.info("MATCH t={} mount={} shot={} barrelWorld={} barrelLocal={} shipUp={} speed={}",
                    level.getGameTime(), ms.getMountFacing(), AimDebug.angles(velocity),
                    AimDebug.angles(worldBarrel(ms)), AimDebug.angles(localBarrel(ms)),
                    ShipAimSolver.toWorldVelocity(new Vec3(0, 1, 0), controllerSubLevel), AimDebug.num(speed));
        }
    }

    private Vec3 worldBarrel(MountState ms) {
        return ShipAimSolver.toWorldVelocity(localBarrel(ms), controllerSubLevel).normalize();
    }

    private static Vec3 localBarrel(MountState ms) {
        PitchOrientedContraptionEntity c = ms.contraption;
        Vec3 center = Vec3.atCenterOf(BlockPos.ZERO);
        return c.toGlobalVector(center.add(Vec3.atLowerCornerOf(c.getInitialOrientation().getNormal())), 0)
                .subtract(c.toGlobalVector(center, 0)).normalize();
    }

    private void logAim(String kind, MountState ms, Vec3 muzzle, Vec3 targetPos, Vec3 relVel, double[] aim,
                        float wantedYaw, float wantedPitch, boolean aligned) {
        if (!CBCAutoTargetConfig.AIM_DEBUG.get() || level.getGameTime() % AimDebug.INTERVAL != 0) return;
        PitchOrientedContraptionEntity c = ms.contraption;
        Vec3 center = Vec3.atCenterOf(BlockPos.ZERO);
        Vec3 localBarrel = localBarrel(ms);
        Vec3 worldBarrel = worldBarrel(ms);
        Vec3 solved = Vec3.directionFromRotation((float) -aim[1], (float) aim[0]).normalize();
        double[] b = ballistics(ms);
        AimDebug.LOG.info("AIM t={} ctrl={} sublevel={} shipUp={} shipVel={} | {} targetPos={} relVel={} dist={} | muzzle={} muzzleRaw={}"
                        + " | solver yaw/pitch={} local wanted={} contraption={} | barrelLocal={} barrelWorld={} errorDeg={} aligned={} | speed={} gravity={} drag={}",
                level.getGameTime(), worldPosition.toShortString(), controllerSubLevel != null,
                AimDebug.vec(ShipAimSolver.toWorldVelocity(new Vec3(0, 1, 0), controllerSubLevel)), AimDebug.vec(getPlatformVelocity()),
                kind, AimDebug.vec(targetPos), AimDebug.vec(relVel), AimDebug.num(muzzle.distanceTo(targetPos)),
                AimDebug.vec(muzzle), AimDebug.vec(c.toGlobalVector(center, 0)),
                AimDebug.angles(aim[0], aim[1]), AimDebug.angles(wantedYaw, wantedPitch),
                AimDebug.angles(ms.contraption.yaw, ms.elevation()),
                AimDebug.angles(localBarrel), AimDebug.angles(worldBarrel),
                AimDebug.num(Math.toDegrees(Math.acos(Mth.clamp(worldBarrel.dot(solved), -1.0, 1.0)))), aligned,
                AimDebug.num(b[0]), b[1], b[2]);
    }

    private static final int TRAVERSE_LEAD_MAX_TICKS = 40;

    private static double estimateTraverseTicks(float currentYaw, float currentPitch,
                                                float prevWantedYaw, float prevWantedPitch,
                                                boolean hasPrev) {
        if (!hasPrev) return 0.0;
        double yawDist   = Math.abs(angleDiff(prevWantedYaw, currentYaw));
        double pitchDist = Math.abs(prevWantedPitch - currentPitch);
        double yawTicks   = yawDist   / YAW_MAX_DEG_PER_TICK;
        double pitchTicks = pitchDist / PITCH_MAX_DEG_PER_TICK;
        return Math.min(Math.max(yawTicks, pitchTicks), TRAVERSE_LEAD_MAX_TICKS);
    }

    private static final float VERTICAL_MOUNT_CLEARANCE = 45.0f;

    private float worldMaxDepression(MountState ms, float sgn) {
        Direction mount = ms.getMountFacing();
        if (mount == Direction.UP) {
            return VERTICAL_MOUNT_CLEARANCE;
        } else if (mount == Direction.DOWN) {
            return 90.0f;
        }
        return CBCAutoTargetConfig.MAX_PITCH_DEPRESSION.get().floatValue();
    }

    private float worldMaxElevation(MountState ms, float sgn) {
        Direction mount = ms.getMountFacing();
        if (mount == Direction.DOWN) {
            return VERTICAL_MOUNT_CLEARANCE;
        } else if (mount == Direction.UP) {
            return 90.0f;
        }
        return CBCAutoTargetConfig.MAX_PITCH_ELEVATION.get().floatValue();
    }

    private record YawClampResult(float clampedYaw, boolean unreachable) {}

    private YawClampResult clampYawToMountFacing(MountState ms, float wantedYaw) {
        float maxOffset = CBCAutoTargetConfig.MAX_YAW_FROM_MOUNT_FACING.get().floatValue();
        if (maxOffset >= 180.0f) return new YawClampResult(wantedYaw, false);
        Direction mount = ms.getMountFacing();
        if (mount.getAxis().isVertical() || ms.vertical() != 0) return new YawClampResult(wantedYaw, false);

        float facingYaw = mount.toYRot();
        float offset    = angleDiff(wantedYaw, facingYaw);
        if (offset > maxOffset) {
            float clamped = (float) Mth.wrapDegrees(facingYaw + maxOffset);
            return new YawClampResult(clamped, true);
        }
        if (offset < -maxOffset) {
            float clamped = (float) Mth.wrapDegrees(facingYaw - maxOffset);
            return new YawClampResult(clamped, true);
        }
        return new YawClampResult(wantedYaw, false);
    }

    private Vec3 getControllerWorldPos() {
        Vec3 local = Vec3.atCenterOf(worldPosition);
        return (controllerSubLevel != null) ? SableCompat.toWorldPos(controllerSubLevel, local) : local;
    }

    private static final double MIN_MUZZLE_OFFSET = 1.0;

    private Vec3 computeRealMuzzlePos(MountState ms) {
        PitchOrientedContraptionEntity c = ms.contraption;
        double len = Math.max(CBCAutoTargetConfig.BARREL_LENGTH.get(), MIN_MUZZLE_OFFSET);
        Direction dir = c.getInitialOrientation();
        Vec3 localMuzzle = Vec3.atCenterOf(BlockPos.ZERO).add(
                dir.getStepX() * len,
                dir.getStepY() * len,
                dir.getStepZ() * len
        );
        Vec3 worldMuzzle = c.toGlobalVector(localMuzzle, 0);
        if (controllerSubLevel != null && SableCompat.isAvailable()) {
            worldMuzzle = SableCompat.toWorldPos(controllerSubLevel, worldMuzzle);
        }
        return worldMuzzle;
    }

    private Vec3 getPlatformVelocity() {
        return (controllerSubLevel != null && SableCompat.isAvailable())
                ? SableCompat.getShipVelocity(controllerSubLevel) : Vec3.ZERO;
    }

    @Nullable
    private ServerLevel resolveServerLevel(Level level) {
        if (level instanceof ServerLevel sl) return sl;
        if (level.getServer() != null) {
            ServerLevel sl = level.getServer().getLevel(level.dimension());
            if (sl != null) return sl;
            return level.getServer().getLevel(Level.OVERWORLD);
        }
        return null;
    }

    private ServerLevel mainLevel(Level level) {
        if (level instanceof ServerLevel sl) return sl;
        if (level.getServer() != null) {
            ServerLevel sl = level.getServer().getLevel(Level.OVERWORLD);
            if (sl != null) return sl;
        }
        if (controllerSubLevel != null)
            return (ServerLevel) level.getServer().getLevel(level.dimension());
        return null;
    }

    @Override
    public BlockState getControllerState() {
        return getBlockState();
    }

    @Override
    public net.minecraft.resources.ResourceLocation getTypeId() {
        return net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(CBCAutoTarget.MOD_ID, "controller");
    }

    @Override
    public boolean isAttachedTo(AbstractContraptionEntity entity) {
        for (MountState ms : mounts) {
            if (ms.contraption == entity) return true;
        }
        return false;
    }

    @Override
    public void attach(PitchOrientedContraptionEntity contraption) {
        if (!(contraption.getContraption() instanceof AbstractMountedCannonContraption)) return;
        for (MountState ms : mounts) {
            if (ms.contraption == contraption) return;
        }

        Direction dir = null;
        BlockPos anchor = null;
        if (contraption.getContraption() != null && contraption.getContraption().anchor != null) {
            anchor = contraption.getContraption().anchor;
            BlockPos diff = anchor.subtract(worldPosition);
            dir = Direction.fromDelta(diff.getX(), diff.getY(), diff.getZ());
        }

        MountState matched = null;
        for (MountState ms : mounts) {
            if (ms.contraption == null) {
                if (dir != null && ms.mountFacing == dir) { matched = ms; break; }
                if (anchor != null && anchor.equals(ms.assembledFromPos)) { matched = ms; break; }
            }
        }
        if (matched != null) {
            matched.contraption = contraption;
            if (matched.mountFacing == null) matched.mountFacing = dir;
            if (matched.assembledFromPos == null) matched.assembledFromPos = anchor;
        } else {
            MountState created = new MountState(contraption, dir, anchor);
            created.initAngles(dir != null ? pendingMountAngles.get(dir) : null);
            mounts.add(created);
        }

        if (level != null && !level.isClientSide) {
            this.running = true;
            setChanged();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    @Override
    public void onStall() {
        if (level != null && !level.isClientSide) setChanged();
    }

    @Override
    public void disassemble() {
        disassembleAllCannons();
    }

    @Override
    public BlockPos getControllerBlockPos() {
        return worldPosition;
    }

    @Override
    public void markForReassembly() {
        for (MountState ms : mounts) {
            if (ms.contraption != null) {
                ms.contraption.disassemble();
            }
        }
        mounts.clear();
        setChanged();
    }

    @Override
    public Vec3 getDismountPositionForContraption(PitchOrientedContraptionEntity poce) {
        Direction back = poce.getInitialOrientation().getOpposite();
        return Vec3.atBottomCenterOf(worldPosition.relative(back));
    }

    private void assembleCannons(Level level, BlockPos pos) {
        for (Direction dir : Direction.values()) {
            boolean alreadyMounted = false;
            for (MountState ms : mounts) {
                if (ms.mountFacing == dir) { alreadyMounted = true; break; }
            }
            if (alreadyMounted) continue;

            BlockPos assemblyPos = pos.relative(dir);
            if (level.isOutsideBuildHeight(assemblyPos)) continue;
            if (!(level.getBlockState(assemblyPos).getBlock() instanceof CannonContraptionProviderBlock provBlock)) continue;

            AbstractMountedCannonContraption mountedCannon = provBlock.getCannonContraption();
            if (mountedCannon == null) continue;
            try {
                if (!mountedCannon.assemble(level, assemblyPos)) continue;
            } catch (AssemblyException e) {
                lastAssemblyException = e;
                continue;
            }

            Direction facing1 = mountedCannon.initialOrientation();
            mountedCannon.removeBlocksFromWorld(level, BlockPos.ZERO);
            PitchOrientedContraptionEntity contraptionEntity =
                    PitchOrientedContraptionEntity.create(level, mountedCannon, facing1, this);

            MountState ms = new MountState(contraptionEntity, dir, assemblyPos);
            ms.cannonYaw = facing1.toYRot();
            ms.prevCannonYaw = ms.cannonYaw;
            mounts.add(ms);

            resetContraptionToOffset(ms);
            level.addFreshEntity(contraptionEntity);

            this.running = true;
            this.lastAssemblyException = null;
            setChanged();

            AllSoundEvents.CONTRAPTION_ASSEMBLE.playOnServer(level, pos);
            level.sendBlockUpdated(pos, getBlockState(), getBlockState(), 3);
        }
    }

    public void disassembleAllCannons() {
        arcRejected.clear();
        if (!running && mounts.isEmpty()) return;

        for (MountState ms : mounts) {
            if (ms.contraption != null) {
                BlockState controllerStateBackup = level != null ? level.getBlockState(worldPosition) : null;
                CompoundTag controllerNbtBackup = null;
                HolderLookup.Provider controllerNbtBackupReg = null;
                if (level != null) {
                    CompoundTag self = new CompoundTag();
                    saveAdditional(self, level.registryAccess());
                    controllerNbtBackup = self;
                    controllerNbtBackupReg = level.registryAccess();
                }

                resetContraptionToOffset(ms);
                ms.contraption.save(new CompoundTag());
                ms.contraption.disassemble();

                if (level instanceof ServerLevel serverLevel && controllerStateBackup != null
                        && !level.getBlockState(worldPosition).is(controllerStateBackup.getBlock())) {
                    serverLevel.setBlock(worldPosition, controllerStateBackup, 3);
                    BlockEntity restoredBe = serverLevel.getBlockEntity(worldPosition);
                    if (restoredBe instanceof ControllerBlockEntity restoredController
                            && controllerNbtBackup != null) {
                        controllerNbtBackup.put("Inventory", inventory.serializeNBT(controllerNbtBackupReg));
                        restoredController.loadAdditional(controllerNbtBackup, controllerNbtBackupReg);
                        restoredController.setChanged();
                    }
                }

                AllSoundEvents.CONTRAPTION_DISASSEMBLE.playOnServer(level, worldPosition);
            }
        }
        mounts.clear();
        running = false;
        setChanged();
    }

    private void resetContraptionToOffset(MountState ms) {
        if (ms.contraption == null) return;
        ms.contraption.pitch     = 0;
        ms.contraption.yaw       = ms.getContraptionDirection().toYRot();
        ms.cannonPitch     = ms.elevation();
        ms.cannonYaw       = ms.contraption.yaw;
        ms.prevCannonPitch = ms.cannonPitch;
        ms.prevCannonYaw   = ms.cannonYaw;

        ms.contraption.prevPitch = ms.contraption.pitch;
        ms.contraption.prevYaw   = ms.contraption.yaw;

        float vanillaYaw = ms.getContraptionDirection().toYRot();
        ms.contraption.setXRot(ms.contraption.pitch);
        ms.contraption.setYRot(vanillaYaw);
        ms.contraption.xRotO = ms.contraption.getXRot();
        ms.contraption.yRotO = ms.contraption.getYRot();

        ms.contraption.setPos(Vec3.atBottomCenterOf(resolveAssemblyAnchor(ms)));
    }

    private BlockPos resolveAssemblyAnchor(MountState ms) {
        if (ms.contraption != null && ms.contraption.getContraption() != null) {
            BlockPos anchor = ms.contraption.getContraption().anchor;
            if (anchor != null) {
                if (ms.assembledFromPos == null) ms.assembledFromPos = anchor;
                return anchor;
            }
        }
        if (ms.assembledFromPos != null) return ms.assembledFromPos;
        if (ms.mountFacing != null) return worldPosition.relative(ms.mountFacing);
        return worldPosition;
    }

    private void applyRotation(MountState ms) {
        if (ms.contraption == null) return;
        float sgn = ms.getContraptionSign();

        if (!ms.contraption.canBeTurnedByController(this)) {
            float d = -ms.contraption.maximumDepression();
            float e = ms.contraption.maximumElevation();
            ms.cannonPitch = ms.vertical() != 0 ? ms.elevation() : Mth.clamp(ms.contraption.pitch, d, e) * sgn;
            ms.cannonYaw   = ms.contraption.yaw;
        } else {
            ms.contraption.prevPitch = ms.contraption.pitch;
            ms.contraption.prevYaw   = ms.contraption.yaw;
            ms.contraption.pitch = CannonAngles.swapPitch(ms.cannonPitch, ms.vertical(), sgn);
            ms.contraption.yaw   = ms.cannonYaw;
        }
    }

    private void tryTransferToCannon(Level level, MountState ms) {
        if (ms.contraption == null) return;
        if (ms.contraption.getContraption() instanceof MountedBigCannonContraption bigCannon) {
            if (BigCannonBreechFeeder.feed(bigCannon, ms.contraption, inventory)) setChanged();
            return;
        }

        IItemHandler h = ms.contraption.getCapability(Capabilities.ItemHandler.ENTITY);
        if (h == null) return;
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            ItemStack stack = inventory.getStackInSlot(slot);
            if (stack.isEmpty()) continue;
            for (int cs = 0; cs < h.getSlots(); cs++) {
                ItemStack rem = h.insertItem(cs, stack.copy(), false);
                if (rem.getCount() < stack.getCount()) {
                    inventory.setStackInSlot(slot, rem);
                    setChanged();
                    break;
                }
            }
        }
    }

    public boolean isActive() { return active; }
    @Nullable public UUID getOwnerCommanderUUID() { return ownerCommanderUUID; }

    public void setActive(boolean newActive) {
        if (active == newActive || newActive && !isFilled()) return;
        active = newActive;
        if (level == null || level.isClientSide) return;
        if (level instanceof ServerLevel) {
            level.setBlock(worldPosition, getBlockState().setValue(ControllerBlock.ACTIVE, active), 3);
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }

        if (!active) {
            for (MountState ms : mounts) {
                ms.doCancelFire();
                ms.broadcastFireRequested = false;
                ms.invalidateAllCaches();
            }
            ownerCommanderUUID = null;
        }
        currentTargetUUID       = null;
        currentTargetOnSubLevel = false;
        currentTargetInside = false;
        commanderTargetPos = null;
        confirmTicks  = 0;
        losGraceTicks = 0;
        for (MountState ms : mounts) {
            ms.alignedTicks = 0;
            ms.yawDirty     = false;
            ms.pitchDirty   = false;
        }

        if (newActive) {
            int iv   = CBCAutoTargetConfig.SCAN_INTERVAL_TICKS.get();
            int hash = (worldPosition.getX() * 73856093) ^ (worldPosition.getY() * 19349663)
                    ^ (worldPosition.getZ() * 83492791);
            scanTickCounter = Math.abs(hash % iv);

            int transferHash = (worldPosition.getX() * 19349663) ^ (worldPosition.getY() * 83492791)
                    ^ (worldPosition.getZ() * 73856093);
            transferTickCounter = Math.abs(transferHash % TRANSFER_INTERVAL);

            if (SableCompat.isAvailable() && level instanceof ServerLevel sl) {
                controllerSubLevel = SableCompat.getSubLevelForBlock(sl, worldPosition);
                subLevelCacheTimer = 0;
            }
        } else {
            scanTickCounter     = 0;
            transferTickCounter = 0;
            controllerSubLevel  = null;
            subLevelCacheTimer  = SUBLEVEL_CACHE_INTERVAL;
        }
        setChanged();
    }

    public void onPlaced()  { }
    public void onRemoved() { disassembleAllCannons(); }

    private static final java.util.concurrent.ConcurrentHashMap<BlockPos, Boolean> CLIENT_REGISTRY =
            new java.util.concurrent.ConcurrentHashMap<>();

    public static java.util.Set<BlockPos> getClientRegistry() {
        return CLIENT_REGISTRY.keySet();
    }

    private static final java.util.concurrent.ConcurrentHashMap<
            net.minecraft.resources.ResourceKey<Level>,
            java.util.concurrent.ConcurrentHashMap<BlockPos, ControllerBlockEntity>
            > SERVER_REGISTRY = new java.util.concurrent.ConcurrentHashMap<>();

    public static java.util.Collection<ControllerBlockEntity> getControllersInDimension(
            net.minecraft.resources.ResourceKey<Level> dim) {
        java.util.concurrent.ConcurrentHashMap<BlockPos, ControllerBlockEntity> map =
                SERVER_REGISTRY.get(dim);
        return map != null ? map.values() : Collections.emptyList();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && level.isClientSide) {
            CLIENT_REGISTRY.put(worldPosition, Boolean.TRUE);
        } else if (level != null) {
            SERVER_REGISTRY
                    .computeIfAbsent(level.dimension(),
                            k -> new java.util.concurrent.ConcurrentHashMap<>())
                    .put(worldPosition, this);

            if (level instanceof ServerLevel sl) {
                controllerSubLevel = SableCompat.getSubLevelForBlock(sl, worldPosition);
                subLevelCacheTimer = 0;

                if (active) {
                    int iv   = CBCAutoTargetConfig.SCAN_INTERVAL_TICKS.get();
                    int hash = (worldPosition.getX() * 73856093) ^ (worldPosition.getY() * 19349663)
                            ^ (worldPosition.getZ() * 83492791);
                    scanTickCounter = Math.abs(hash % iv);

                    int transferHash = (worldPosition.getX() * 19349663) ^ (worldPosition.getY() * 83492791)
                            ^ (worldPosition.getZ() * 73856093);
                    transferTickCounter = Math.abs(transferHash % TRANSFER_INTERVAL);
                }
            }
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (level != null && level.isClientSide) {
            CLIENT_REGISTRY.remove(worldPosition);
        } else if (level != null) {
            java.util.concurrent.ConcurrentHashMap<BlockPos, ControllerBlockEntity> map =
                    SERVER_REGISTRY.get(level.dimension());
            if (map != null) map.remove(worldPosition, this);
        }
    }

    @Override public Component getDisplayName() {
        return this.getBlockState().getBlock().getName();
    }

    @Override public AbstractContainerMenu createMenu(int id, Inventory inv, Player player) {
        if (player instanceof ServerPlayer sp) {
            PacketDistributor.sendToPlayer(sp, new SyncWhitelistPacket(
                    worldPosition, filterData.isWhitelistEnabled(),
                    new ArrayList<>(filterData.getWhitelist())));
        }
        return new ControllerMenu(id, inv, this);
    }

    public ItemStackHandler getInventory()       { return inventory; }
    public int              getFilterMask()       { return filterData.getMask(); }
    public void             setFilterMask(int m)  { filterData.setMask(m); setChanged(); }
    public TargetFilterData getFilterData()       { return filterData; }

    public boolean isAllowHorizontal() { return allowHorizontal; }
    public boolean isAllowVertical()   { return allowVertical; }
    public boolean isIndirectFire()    { return indirectFire; }

    public void setIndirectFire(boolean v) {
        this.indirectFire = v;
        if (level instanceof ServerLevel sl) {
            dropEntityTarget(sl);
            commanderTargetPos = null;
            arcRejected.clear();
            for (MountState ms : mounts) {
                ms.invalidateAllCaches();
                ms.busyUntil.clear();
                ms.pendingKey = null;
            }
        }
        setChanged();
    }

    public void setAllowHorizontal(boolean v) {
        this.allowHorizontal = v;
        if (!v) {
            for (MountState ms : mounts) ms.yawDirty = false;
        }
        setChanged();
    }

    public void setAllowVertical(boolean v) {
        this.allowVertical = v;
        if (!v) {
            for (MountState ms : mounts) ms.pitchDirty = false;
        }
        setChanged();
    }

    public int  getFireFrequency() { return fireFrequency; }

    public void setFireFrequency(int freq) {
        this.fireFrequency = Math.max(0, Math.min(9999, freq));
        setChanged();
    }

    public void applyFromCommander(TargetFilterData cf, boolean activate, BlockPos srcCommanderPos, @Nullable UUID srcCommanderUUID) {
        if (!isFilled()) return;
        if (activate) {
            if (ownerCommanderUUID != null && !ownerCommanderUUID.equals(srcCommanderUUID)) {
                return;
            }
            ownerCommanderUUID = srcCommanderUUID;
            filterData.setMask(cf.getMask());
            filterData.setWhitelistEnabled(cf.isWhitelistEnabled());
            filterData.replaceWhitelist(new ArrayList<>(cf.getWhitelist()));
            this.commanderPos = srcCommanderPos;
            if (SableCompat.isAvailable() && level instanceof ServerLevel sl) {
                controllerSubLevel = SableCompat.getSubLevelForBlock(sl, worldPosition);
                subLevelCacheTimer = 0;
            }
            if (!active) setActive(true);
        } else {
            if (ownerCommanderUUID != null && !ownerCommanderUUID.equals(srcCommanderUUID)) {
                return;
            }
            filterData.setMask(cf.getMask());
            filterData.setWhitelistEnabled(cf.isWhitelistEnabled());
            filterData.replaceWhitelist(new ArrayList<>(cf.getWhitelist()));
            this.commanderPos = srcCommanderPos;
            ownerCommanderUUID = null;
            setActive(false);
        }
        setChanged();
    }

    public void applyFromCommander(TargetFilterData cf, boolean activate, BlockPos srcCommanderPos) {
        applyFromCommander(cf, activate, srcCommanderPos, null);
    }

    public void applyFromCommander(TargetFilterData cf, boolean activate) {
        applyFromCommander(cf, activate, this.commanderPos, null);
    }

    @Override
    public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider reg) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("Active", active);
        tag.putBoolean("AllowHorizontal", allowHorizontal);
        tag.putBoolean("AllowVertical",   allowVertical);
        tag.putBoolean("IndirectFire",    indirectFire);
        tag.putInt("FireFrequency", fireFrequency);
        net.minecraft.nbt.ListTag mountsList = new net.minecraft.nbt.ListTag();
        for (MountState ms : mounts) {
            CompoundTag mt = new CompoundTag();
            mt.putFloat("CannonYaw",   ms.cannonYaw);
            mt.putFloat("CannonPitch", ms.cannonPitch);
            if (ms.mountFacing != null) mt.putInt("MountFacing", ms.mountFacing.get3DDataValue());
            if (ms.assembledFromPos != null) mt.putLong("AssembledFromPos", ms.assembledFromPos.asLong());
            if (ms.contraption != null) mt.putInt("ContraptionId", ms.contraption.getId());
            mountsList.add(mt);
        }
        tag.put("Mounts", mountsList);
        return tag;
    }

    public void writeSafeNbt(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put("Inventory", inventory.serializeNBT(registries));
        filterData.saveToNBT(tag);
        schematicBackup = null;
        schematicBackupRegistries = null;
    }

    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        tag.put("Inventory", inventory.serializeNBT(reg));
        if (!guardian.isEmpty()) tag.put("Guardian", guardian.saveOptional(reg));
        tag.putBoolean("Active", active);
        if (currentTargetUUID   != null) tag.putUUID("CurrentTargetUUID",  currentTargetUUID);
        if (commanderPos        != null) tag.putLong("CommanderPos",        commanderPos.asLong());
        if (commanderTargetPos  != null) tag.putLong("CommanderTargetPos",  commanderTargetPos.asLong());
        if (ownerCommanderUUID  != null) tag.putUUID("OwnerCommanderUUID",  ownerCommanderUUID);
        tag.putBoolean("AllowHorizontal", allowHorizontal);
        tag.putBoolean("AllowVertical",   allowVertical);
        tag.putBoolean("IndirectFire",    indirectFire);
        tag.putInt("FireFrequency", fireFrequency);
        net.minecraft.nbt.ListTag mountsList = new net.minecraft.nbt.ListTag();
        for (MountState ms : mounts) {
            CompoundTag mt = new CompoundTag();
            if (ms.mountFacing != null) mt.putInt("MountFacing", ms.mountFacing.get3DDataValue());
            if (ms.assembledFromPos != null) mt.putLong("AssembledFromPos", ms.assembledFromPos.asLong());
            mt.putFloat("CannonYaw",   ms.cannonYaw);
            mt.putFloat("CannonPitch", ms.cannonPitch);
            mountsList.add(mt);
        }
        tag.put("Mounts", mountsList);
        filterData.saveToNBT(tag);
    }

    @Nullable private CompoundTag schematicBackup = null;
    private HolderLookup.Provider schematicBackupRegistries = null;

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);

        if (tag.contains("Mounts")) {
            net.minecraft.nbt.ListTag mountsList = tag.getList("Mounts", net.minecraft.nbt.Tag.TAG_COMPOUND);
            for (int i = 0; i < mountsList.size(); i++) {
                CompoundTag mt = mountsList.getCompound(i);
                Direction facing = mt.contains("MountFacing") ? Direction.from3DDataValue(mt.getInt("MountFacing")) : null;
                BlockPos assembledPos = mt.contains("AssembledFromPos") ? BlockPos.of(mt.getLong("AssembledFromPos")) : null;
                int contraptionId = mt.contains("ContraptionId") ? mt.getInt("ContraptionId") : -1;

                MountState target = null;
                if (contraptionId != -1) {
                    for (MountState ms : mounts) {
                        if (ms.contraption != null && ms.contraption.getId() == contraptionId) { target = ms; break; }
                    }
                }
                if (target == null && facing != null) {
                    for (MountState ms : mounts) {
                        if (ms.mountFacing == facing) { target = ms; break; }
                    }
                }
                if (target == null && assembledPos != null) {
                    for (MountState ms : mounts) {
                        if (assembledPos.equals(ms.assembledFromPos)) { target = ms; break; }
                    }
                }
                if (target == null && facing != null && mt.contains("CannonYaw") && mt.contains("CannonPitch")) {
                    pendingMountAngles.put(facing, new float[]{mt.getFloat("CannonYaw"), mt.getFloat("CannonPitch")});
                }
                if (target == null && level != null && level.isClientSide) {
                    target = new MountState(null, facing, assembledPos);
                    mounts.add(target);
                }
                if (target != null) {
                    if (mt.contains("CannonYaw"))   target.cannonYaw   = mt.getFloat("CannonYaw");
                    if (mt.contains("CannonPitch")) target.cannonPitch = mt.getFloat("CannonPitch");
                    if (facing != null)             target.mountFacing = facing;
                    if (assembledPos != null)       target.assembledFromPos = assembledPos;
                }
            }
        }

        if (tag.contains("CannonYaw") && !mounts.isEmpty()) {
            mounts.get(0).cannonYaw = tag.getFloat("CannonYaw");
        }
        if (tag.contains("CannonPitch") && !mounts.isEmpty()) {
            mounts.get(0).cannonPitch = tag.getFloat("CannonPitch");
        }

        boolean hasRealData = tag.contains("Inventory") || tag.contains("FilterMask");

        if (!hasRealData && schematicBackup != null) {
            CompoundTag backup = schematicBackup;
            HolderLookup.Provider backupReg = schematicBackupRegistries;
            if (backup.contains("Inventory")) inventory.deserializeNBT(backupReg, backup.getCompound("Inventory"));
            filterData.loadFromNBT(backup);
            subLevelCacheTimer = SUBLEVEL_CACHE_INTERVAL;
            return;
        }

        if (tag.contains("Inventory")) inventory.deserializeNBT(reg, tag.getCompound("Inventory"));
        guardian           = ItemStack.parseOptional(reg, tag.getCompound("Guardian"));
        active             = tag.getBoolean("Active");
        currentTargetUUID  = tag.hasUUID("CurrentTargetUUID")  ? tag.getUUID("CurrentTargetUUID")             : null;
        commanderPos       = tag.contains("CommanderPos")      ? BlockPos.of(tag.getLong("CommanderPos"))      : null;
        commanderTargetPos = tag.contains("CommanderTargetPos")? BlockPos.of(tag.getLong("CommanderTargetPos")): null;
        ownerCommanderUUID = tag.hasUUID("OwnerCommanderUUID") ? tag.getUUID("OwnerCommanderUUID")            : null;
        allowHorizontal    = !tag.contains("AllowHorizontal") || tag.getBoolean("AllowHorizontal");
        allowVertical      = !tag.contains("AllowVertical")   || tag.getBoolean("AllowVertical");
        indirectFire       = tag.getBoolean("IndirectFire");
        fireFrequency      = tag.contains("FireFrequency") ? tag.getInt("FireFrequency") : 0;

        if (tag.contains("MountFacing") && !tag.contains("Mounts")) {
            Direction legacyFacing = Direction.from3DDataValue(tag.getInt("MountFacing"));
            if (!mounts.isEmpty()) {
                mounts.get(0).mountFacing = legacyFacing;
            }
        }

        filterData.loadFromNBT(tag);
        subLevelCacheTimer = SUBLEVEL_CACHE_INTERVAL;

        if (hasRealData) {
            schematicBackup = tag.copy();
            schematicBackupRegistries = reg;
        }
    }

    private static float angleDiff(float target, float current) {
        float d = target - current;
        while (d >  180f) d -= 360f;
        while (d < -180f) d += 360f;
        return d;
    }
}