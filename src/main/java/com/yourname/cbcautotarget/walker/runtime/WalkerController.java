package com.yourname.cbcautotarget.walker.runtime;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import com.yourname.cbcautotarget.CBCAutoTargetConfig;
import com.yourname.cbcautotarget.compat.SableCompat;
import com.yourname.cbcautotarget.walker.core.LegKinematics;
import com.yourname.cbcautotarget.walker.core.StandPose;
import com.yourname.cbcautotarget.walker.core.WalkerFsm;
import com.yourname.cbcautotarget.walker.drive.JointDriver;
import com.yourname.cbcautotarget.walker.drive.SynaxisJointDriver;
import com.yourname.cbcautotarget.walker.model.LegSpec;
import com.yourname.cbcautotarget.walker.model.Rig;
import com.yourname.cbcautotarget.walker.model.WalkCommand;
import com.yourname.cbcautotarget.walker.model.WalkerStatus;
import com.yourname.cbcautotarget.walker.scan.LegScanner;
import com.yourname.cbcautotarget.walker.scan.RigBuilder;
import com.yourname.cbcautotarget.walker.scan.ScanReport.LegStatus;
import com.yourname.cbcautotarget.walker.terrain.FootProbe;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

public final class WalkerController {
    private static final Logger LOG = LogUtils.getLogger();
    private static final int SCAN_EVERY = 10;
    private static final int STABLE_SCANS = 3;
    private static final int MAX_SCANS = 60;
    private static final int MAX_LEGS = 8;
    private static final double ANGLE_TOL = 0.05;
    private static final double POS_TOL = 0.1;
    private static final double FOOT_MATCH = 2;

    public record Limb(LegSpec spec, JointDriver[] drivers, BlockPos[] motors, BlockPos foot) {}

    private final WalkerFsm fsm = new WalkerFsm();
    private static final Gson POSE = new GsonBuilder().serializeSpecialFloatingPointValues().create();

    private Rig last, pose;
    private boolean captured;
    private int stable, scans, timer;
    private String problem = "";
    private WalkerStatus logged = fsm.status();
    private volatile List<Limb> limbs;
    private volatile String fault;

    public String savePose() {
        return pose == null ? "" : POSE.toJson(pose);
    }

    public void loadPose(String json) {
        try {
            Rig r = json.isBlank() ? null : POSE.fromJson(json, Rig.class);
            pose = r == null || r.legs().isEmpty() ? null : r;
        } catch (RuntimeException e) {
            pose = null;
        }
    }

    public boolean takeCaptured() {
        boolean c = captured;
        captured = false;
        return c;
    }

    public WalkerStatus status() {
        return fsm.status();
    }

    public void stop() {
        limbs = null;
        fault = null;
        last = null;
        stable = 0;
        scans = 0;
        fsm.enable(false);
    }

    public void serverTick(ServerLevel level, BlockPos pos, Direction facing, boolean enabled, WalkCommand cmd) {
        if (!enabled || !CBCAutoTargetConfig.WALKER_ENABLED.get()) {
            if (fsm.state() != WalkerStatus.State.OFF) stop();
        } else {
            if (fsm.state() == WalkerStatus.State.OFF) fsm.enable(true);
            if (fault != null) fsm.fail(fault);
            if (++timer >= SCAN_EVERY) {
                timer = 0;
                switch (fsm.state()) {
                    case SCANNING -> scanStep(level, pos, facing);
                    case READY, WALKING -> health();
                    default -> {}
                }
            }
            fsm.moving(!cmd.equals(WalkCommand.ZERO));
        }
        if (!fsm.status().equals(logged)) {
            logged = fsm.status();
            LOG.info("[walker] {} {} {}", pos, logged.state(), logged.reason());
        }
    }

    private void scanStep(ServerLevel level, BlockPos pos, Direction facing) {
        if (!SynaxisJointDriver.available()) {
            fsm.fail("Synaxis not loaded");
            return;
        }
        if (++scans > MAX_SCANS) scans = 0;
        Optional<LegScanner.Result> r = facing.getAxis().isVertical() ? Optional.empty() : LegScanner.scan(level, pos, facing);
        if (facing.getAxis().isVertical()) problem = "Soul must face horizontally";
        else if (r.isEmpty()) problem = "hull not available yet";
        else problem = check(level, r.get());
        if (!problem.isEmpty()) {
            stable = 0;
            last = null;
            fsm.note("scanning: " + problem.lines().findFirst().orElse(problem));
            return;
        }
        Rig rig = r.get().output().rig();
        boolean same = last != null && last.similar(rig, ANGLE_TOL, POS_TOL);
        stable = same ? stable + 1 : 1;
        if (!same && last != null) problem = "pose changes between scans";
        last = rig;
        fsm.note(stable >= STABLE_SCANS ? "scanning" : "scanning: " + (problem.isEmpty() ? "waiting for stability " + stable + "/" + STABLE_SCANS : problem));
        if (stable < STABLE_SCANS) return;
        RigBuilder.Output o = r.get().output();
        if (pose != null && pose.fits(o.rig(), Rig.SAVED_TOL) && !StandPose.tilted(pose) && !StandPose.cramped(pose)) o = new RigBuilder.Output(pose, o.report(), o.renames(), o.binds());
        else {
            StandPose.Aligned aligned = StandPose.align(o.rig());
            aligned.notes().forEach(n -> LOG.info("[walker] {}", n));
            o = new RigBuilder.Output(aligned.rig(), o.report(), o.renames(), o.binds());
        }
        build(level, pos, facing, o);
    }

    private String check(ServerLevel level, LegScanner.Result r) {
        RigBuilder.Output o = r.output();
        if (!r.complete()) return "incomplete scan";
        if (o.report().count(LegStatus.OK) != o.report().legs().size() || o.rig().legs().isEmpty()) return o.report().text();
        for (RigBuilder.Bind b : o.binds()) {
            if (driver(level, b) == null) return "missing motor " + b.id();
        }
        return "";
    }

    private static BlockPos at(RigBuilder.Bind b) {
        String[] c = b.id().substring(b.id().lastIndexOf(':') + 1).split(",");
        return new BlockPos(Integer.parseInt(c[0]), Integer.parseInt(c[1]), Integer.parseInt(c[2]));
    }

    private static JointDriver driver(ServerLevel level, RigBuilder.Bind b) {
        BlockEntity be = SableCompat.findBlockEntityInSubLevels(level, at(b));
        return be == null ? null : SynaxisJointDriver.of(be);
    }

    private void build(ServerLevel level, BlockPos pos, Direction facing, RigBuilder.Output o) {
        Rig rig = o.rig();
        int count = rig.legs().size();
        if (count < 2 || count > MAX_LEGS || count % 2 != 0) {
            problem = "unsupported leg count: " + count;
            fsm.note("scanning: " + problem);
            stable = 0;
            return;
        }
        try {
            String unfit = LegKinematics.unfit(rig);
            if (!unfit.isEmpty()) {
                fsm.fail(unfit);
                return;
            }
            ServerSubLevel hull = SableCompat.getSubLevelForBlock(level, pos);
            List<BlockPos> feet = SableCompat.footBlocks(level, pos);
            List<Limb> built = new ArrayList<>();
            for (LegSpec spec : rig.legs()) {
                List<RigBuilder.Bind> binds = new ArrayList<>(o.binds().stream().filter(b -> b.slot().equals(spec.slot())).toList());
                binds.sort(Comparator.comparingInt(RigBuilder.Bind::joint));
                JointDriver[] drivers = new JointDriver[spec.joints().size()];
                double[] q = new double[drivers.length];
                for (int j = 0; j < drivers.length; j++) {
                    drivers[j] = driver(level, binds.get(j));
                    q[j] = drivers[j].angle();
                }
                BlockPos foot = hull == null ? null : foot(level, hull, feet, FootProbe.toWorld(hull, pos, facing, new LegKinematics(spec).fk(q).tip()));
                built.add(new Limb(spec, drivers, binds.stream().map(WalkerController::at).toArray(BlockPos[]::new), foot));
            }
            fault = null;
            if (!StandPose.tilted(rig)) {
                captured |= pose != rig;
                pose = rig;
            }
            if (CBCAutoTargetConfig.WALKER_DEBUG.get()) LOG.info("[walker] rig {}", POSE.toJson(rig));
            limbs = built;
            fsm.ready();
        } catch (RuntimeException e) {
            fsm.fail(String.valueOf(e.getMessage()));
        }
    }

    private static BlockPos foot(ServerLevel level, ServerSubLevel hull, List<BlockPos> feet, Vec3 tip) {
        BlockPos found = null;
        double best = FOOT_MATCH;
        for (BlockPos p : feet) {
            FootProbe.Sole s = FootProbe.sole(level, p);
            if (s == null || s.body() == hull || s.world().distanceTo(tip) >= best) continue;
            best = s.world().distanceTo(tip);
            found = p;
        }
        return found;
    }

    public List<Limb> limbs() {
        return limbs;
    }

    private void health() {
        List<Limb> l = limbs;
        if (l == null) return;
        for (Limb limb : l)
            for (JointDriver d : limb.drivers())
                if (!d.connected()) {
                    fault = "motor " + d.deviceName() + " disconnected";
                    fsm.fail(fault);
                    return;
                }
    }
}
