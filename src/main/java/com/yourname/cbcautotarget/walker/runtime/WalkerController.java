package com.yourname.cbcautotarget.walker.runtime;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import com.yourname.cbcautotarget.CBCAutoTargetConfig;
import com.yourname.cbcautotarget.compat.SableCompat;
import com.yourname.cbcautotarget.walker.core.BellyLift;
import com.yourname.cbcautotarget.walker.core.FootPlan;
import com.yourname.cbcautotarget.walker.core.FreeGait;
import com.yourname.cbcautotarget.walker.core.GaitEngine;
import com.yourname.cbcautotarget.walker.core.HullAssist;
import com.yourname.cbcautotarget.walker.core.JointLimiter;
import com.yourname.cbcautotarget.walker.core.LegKinematics;
import com.yourname.cbcautotarget.walker.core.PinRule;
import com.yourname.cbcautotarget.walker.core.RigProfile;
import com.yourname.cbcautotarget.walker.core.StancePlanner;
import com.yourname.cbcautotarget.walker.core.StandPose;
import com.yourname.cbcautotarget.walker.core.V3;
import com.yourname.cbcautotarget.walker.core.WalkerFsm;
import com.yourname.cbcautotarget.walker.drive.JointDriver;
import com.yourname.cbcautotarget.walker.drive.SynaxisJointDriver;
import com.yourname.cbcautotarget.walker.model.JointSpec;
import com.yourname.cbcautotarget.walker.model.LegSpec;
import com.yourname.cbcautotarget.walker.model.PresetDef;
import com.yourname.cbcautotarget.walker.model.Rig;
import com.yourname.cbcautotarget.walker.model.WalkCommand;
import com.yourname.cbcautotarget.walker.model.WalkerStatus;
import com.yourname.cbcautotarget.walker.preset.Presets;
import com.yourname.cbcautotarget.walker.scan.LegScanner;
import com.yourname.cbcautotarget.walker.scan.RigBuilder;
import com.yourname.cbcautotarget.walker.scan.ScanReport.LegStatus;
import com.yourname.cbcautotarget.walker.terrain.FootProbe;
import com.yourname.cbcautotarget.walker.terrain.PlantManager;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.slf4j.Logger;

public final class WalkerController {
    private static final Logger LOG = LogUtils.getLogger();
    private static final int SCAN_EVERY = 10;
    private static final int STABLE_SCANS = 3;
    private static final double SHIFT_CAP = 2.5;
    private static final int MAX_SCANS = 60;
    private static final double ANGLE_TOL = 0.05;
    private static final double POS_TOL = 0.1;
    private static final V3 BODY_UP = new V3(0, 1, 0);
    private static final double PROBE_MARGIN = 0.5;
    private static final double CONTACT_ABOVE = 0.25;
    private static final double CONTACT_BELOW = 0.3;
    private static final double BRAKE_RATE = 4;
    private static final double FOOT_MATCH = 2;
    private static final double AIR_GRACE = 0.5;
    private static final double LAG_WARMUP = 2.5;
    private static final double LAG_PACE = 0.3;
    private static final double LAG_STALL_TIMEOUT = 2.5;
    private static final double PACE_RATE = 4;
    private static final double TILT_SLOW = 8;
    private static final double TILT_SLOW_COS = Math.cos(Math.toRadians(TILT_SLOW));
    private static final double TILT_STOP = 18;
    private static final double LEVEL_MIN_UP = 0.7;
    private static final double FOOT_GAP = 0.6;
    private static final double NORMAL_RATE = 6;
    private static final double CLEAR_MARGIN = 0.3;
    private static final double CLEAR_UNTIL = 0.75;
    private static final double STEP_UP = 0.25;
    private static final double LIFT_OK = 0.1;
    private static final double MAXED_AFTER = 0.5;
    private static final double STALL_TIMEOUT = 1.5;
    private static final double BELLY_EVERY = 0.1;
    private static final int BELLY_AHEAD = 1;
    private static final double BELLY_ABOVE = 1.5;
    private static final double TWIST_BOOST = 2;
    private static final double SPOT_EVERY = 0.1;
    private static final double SPOT_STALE = 0.5;
    private static final double SPOT_MOVE = 0.1;
    private static final double SPOT_SLACK = 1;
    private static final double SPOT_SPACE = 0.5;
    private static final int PLAN_PASSES = 3;

    public record Limb(LegSpec spec, JointDriver[] drivers, BlockPos[] motors, BlockPos foot) {}

    private static final class Leg {
        LegSpec spec;
        BlockPos[] motors;
        final LegKinematics kin;
        final JointDriver[] drivers;
        final JointLimiter[] limiters;
        double[] q, sent;
        double lag, gap = Double.NaN, pickAge, liftY = Double.NaN;
        FootPlan.Pick pick;
        V3 lastLand;
        BlockPos foot;
        char ik = '0';
        boolean grounded = true;
        int spot;
        V3 slope = new V3(0, 0, 0), normal = BODY_UP;

        Leg(LegKinematics kin, JointDriver[] drivers, JointLimiter[] limiters, double[] q) {
            this.kin = kin;
            this.drivers = drivers;
            this.limiters = limiters;
            this.q = q;
            this.sent = q.clone();
        }
    }

    private record Run(GaitEngine engine, Leg[] legs, StancePlanner planner, PlantManager plants, double maxStep, boolean stick, double force, double assist, double spot, double twist, BellyLift belly, List<ServerSubLevel> bodies) {}

    private final WalkerFsm fsm = new WalkerFsm();
    private static final Gson POSE = new GsonBuilder().serializeSpecialFloatingPointValues().create();

    private Rig last, pose;
    private boolean captured;
    private int stable, scans, timer, logTimer;
    private double lastYaw;
    private volatile double yaw, tilt;
    private String problem = "";
    private WalkerStatus logged = fsm.status();
    private volatile Run run;
    private volatile WalkCommand command = WalkCommand.ZERO;
    private volatile Direction facing = Direction.SOUTH;
    private volatile String fault;
    private volatile String profile = "";
    private double[] offsets = new double[0];
    private double airtime = AIR_GRACE;
    private double age, pace = 1, bellyAge, stallAge, lagStall;
    private volatile double assisted, lifted;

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
        WalkerStatus s = fsm.status();
        boolean up = s.state() == WalkerStatus.State.READY || s.state() == WalkerStatus.State.WALKING;
        return up && !profile.isEmpty() ? new WalkerStatus(s.state(), profile) : s;
    }

    public void stop() {
        Run r = run;
        if (r != null) r.plants().releaseAll();
        run = null;
        airtime = AIR_GRACE;
        stallAge = 0;
        lagStall = 0;
        assisted = 0;
        lifted = 0;
        fault = null;
        profile = "";
        last = null;
        stable = 0;
        scans = 0;
        fsm.enable(false);
    }

    public void serverTick(ServerLevel level, BlockPos pos, Direction facing, boolean enabled, WalkCommand cmd) {
        command = cmd;
        this.facing = facing;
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
            if (CBCAutoTargetConfig.WALKER_TRACE.get() && (fsm.state() == WalkerStatus.State.READY || fsm.state() == WalkerStatus.State.WALKING)) trace(level.getGameTime(), pos, cmd);
            if (CBCAutoTargetConfig.WALKER_DEBUG.get() && !CBCAutoTargetConfig.WALKER_CARRY.get() && (fsm.state() == WalkerStatus.State.READY || fsm.state() == WalkerStatus.State.WALKING) && ++logTimer >= 20) {
                logTimer = 0;
                double y = yaw;
                LOG.info("[walker] {} cmd vx={} vz={} omega={} yaw={} dyaw/s={} tilt={}", pos, cmd.vx(), cmd.vz(), cmd.omega(), y, ((y - lastYaw + 540) % 360) - 180, tilt);
                lastYaw = y;
                logFeet(pos);
                logGround(level, pos, facing);
            }
        }
        if (!fsm.status().equals(logged)) {
            logged = fsm.status();
            LOG.info("[walker] {} {} {}", pos, logged.state(), logged.reason());
        }
    }

    private static double round(double v) {
        return Double.isFinite(v) ? Math.round(v * 100) / 100.0 : v;
    }

    private void trace(long time, BlockPos pos, WalkCommand cmd) {
        Run r = run;
        if (r == null) return;
        StringBuilder sb = new StringBuilder("[walker] ").append(pos).append(" trace t=").append(time).append(" vx=").append(cmd.vx()).append(" vz=").append(cmd.vz()).append(" om=").append(cmd.omega())
                .append(" hold=").append(r.engine().hold()).append(" pace=").append(round(pace)).append(" sup=").append(round(r.engine().support())).append(" tilt=").append(round(tilt));
        for (int i = 0; i < r.legs().length; i++) {
            Leg l = r.legs()[i];
            sb.append(" | ").append(i).append(" sw=").append(r.planner().swinging(i) ? 1 : 0).append(" ct=").append(l.grounded ? 1 : 0).append(" gap=").append(round(l.gap))
                    .append(" tw=").append(round(r.planner().twist(i))).append(" off=").append(round(i < offsets.length ? offsets[i] : 0)).append(" pl=").append(r.plants().state(i)).append(" tq=");
            for (int j = 0; j < l.drivers.length; j++) sb.append(j > 0 ? "," : "").append(round(l.drivers[j].torque()));
        }
        LOG.info(sb.toString());
    }

    private void logFeet(BlockPos pos) {
        Run r = run;
        if (r == null) return;
        StringBuilder ik = new StringBuilder();
        StringBuilder spot = new StringBuilder();
        for (Leg l : r.legs()) {
            ik.append(l.ik);
            spot.append(l.spot);
        }
        LOG.info("[walker] {} terrain off={} planted={} ik={} spot={} assist={} lift={} slope={}/{} lag={} pace={} shift={}/{} support={} hold={} stall={}", pos, Arrays.toString(offsets), planted(r), ik, spot, assisted, lifted,
                r.planner().slopeX(), r.planner().slopeZ(),
                Arrays.stream(r.legs()).map(l -> String.format(java.util.Locale.ROOT, "%.2f", l.lag)).toList(), pace,
                r.engine().shift().x(), r.engine().shift().z(), r.engine().support(), r.engine().hold(), String.format(java.util.Locale.ROOT, "%.2f", stallAge));
        StringBuilder joints = new StringBuilder();
        for (int i = 0; i < r.legs().length; i++) {
            Leg l = r.legs()[i];
            joints.append(i > 0 ? " | " : "").append(r.planner().swinging(i) ? "S " : "");
            for (int j = 0; j < l.drivers.length; j++)
                joints.append(j > 0 ? " " : "").append(String.format(java.util.Locale.ROOT, "%.2f>%.2f/%.1f/%.0f", l.drivers[j].angle(), l.sent[j], l.drivers[j].speed(), l.drivers[j].torque()));
        }
        LOG.info("[walker] {} joints real>sent/speed/torque {}", pos, joints);
    }

    private void logGround(ServerLevel level, BlockPos pos, Direction facing) {
        Run r = run;
        ServerSubLevel hull = SableCompat.getSubLevelForBlock(level, pos);
        if (r == null || hull == null) return;
        StringBuilder sb = new StringBuilder();
        for (Leg l : r.legs()) {
            FootProbe.Sole s = l.foot == null ? null : FootProbe.sole(level, l.foot);
            if (s == null) {
                sb.append(" -");
                continue;
            }
            double[] real = new double[l.drivers.length];
            for (int j = 0; j < real.length; j++) real[j] = l.drivers[j].angle();
            double away = s.world().distanceTo(FootProbe.toWorld(hull, pos, facing, l.kin.fk(real).tip()));
            sb.append(String.format(java.util.Locale.ROOT, " %.2f/%.2f", s.world().y - FootProbe.ground(level, s.world(), 1, 6), away));
        }
        Vec3 at = SableCompat.toWorldPos(hull, pos.getCenter());
        LOG.info("[walker] {} ground at={} gap/away={}", pos, String.format(java.util.Locale.ROOT, "%.1f %.1f %.1f", at.x, at.y, at.z), sb);
    }

    private static String planted(Run r) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < r.legs().length; i++) sb.append(r.plants().state(i));
        return sb.toString();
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

    private void report(ServerLevel level, BlockPos pos, Direction facing, Rig rig, GaitEngine engine, Leg[] legs, List<List<RigBuilder.Bind>> binds) {
        Map<String, List<String>> drives = new LinkedHashMap<>();
        for (int i = 0; i < legs.length; i++)
            for (int j = 0; j < legs[i].drivers.length; j++)
                drives.computeIfAbsent(legs[i].drivers[j].drive(), k -> new ArrayList<>()).add(rig.legs().get(i).slot().side() + "" + rig.legs().get(i).slot().index() + "." + (j + 1));
        boolean mixed = drives.size() > 1;
        if (mixed) LOG.warn("[walker] leg drives differ: {}", drives);
        else LOG.info("[walker] leg drives: {}", drives);
        ServerSubLevel hull = SableCompat.getSubLevelForBlock(level, pos);
        List<ServerSubLevel> bodies = SableCompat.structureBodies(level, pos);
        V3 com = hull == null ? null : massCentre(hull, pos, facing, bodies);
        if (com == null) return;
        double total = 0;
        for (ServerSubLevel b : bodies) total += mass(b);
        if (total <= 0) return;
        double[] legMass = new double[legs.length];
        V3[] feet = new V3[legs.length];
        for (int i = 0; i < legs.length; i++) {
            java.util.Set<ServerSubLevel> own = new java.util.HashSet<>();
            for (RigBuilder.Bind b : binds.get(i)) own.add(SableCompat.getSubLevelForBlock(level, at(b)));
            FootProbe.Sole s = legs[i].foot == null ? null : FootProbe.sole(level, legs[i].foot);
            if (s != null) own.add(s.body());
            own.remove(hull);
            own.remove(null);
            for (ServerSubLevel b : own) legMass[i] += mass(b);
            feet[i] = engine.stand(i);
        }
        double legs3 = Arrays.stream(legMass).sum();
        RigProfile p = RigProfile.of(feet, com, total - legs3, legMass, engine.stepLength());
        double configured = CBCAutoTargetConfig.WALKER_SHIFT.get(), shift = p.shiftFor(configured, SHIFT_CAP);
        LOG.info("[walker] profile: {}", p.text());
        if (shift > configured) LOG.info("[walker] weight_shift {} raised to {} by scan pose", configured, String.format(java.util.Locale.ROOT, "%.2f", shift));
        if (p.warns(shift)) LOG.warn("[walker] weight_shift {} below estimate {}: hull may not move the center of mass over the support in time", shift, String.format(java.util.Locale.ROOT, "%.2f", p.shift()));
        double support = CBCAutoTargetConfig.WALKER_SUPPORT.get(), floor = p.warns(shift) ? support : p.floor(support);
        if (shift > configured || engine instanceof FreeGait && floor > support) {
            engine.balance(shift, floor, CBCAutoTargetConfig.WALKER_HOLD.get(), CBCAutoTargetConfig.WALKER_CONTACT.get());
            if (floor > support) LOG.info("[walker] support_margin {} raised to {} by structure profile", support, String.format(java.util.Locale.ROOT, "%.2f", floor));
        }
        profile = p.brief(shift) + (mixed ? ", drives differ" : "");
    }

    private static double mass(ServerSubLevel b) {
        return b.isRemoved() || b.getMassTracker() == null ? 0 : b.getMassTracker().getMass();
    }

    private void build(ServerLevel level, BlockPos pos, Direction facing, RigBuilder.Output o) {
        Rig rig = o.rig();
        PresetDef preset = Presets.pick(rig.legs().size(), CBCAutoTargetConfig.WALKER_PRESET.get());
        if (preset == null) {
            problem = "no preset for leg count: " + rig.legs().size();
            fsm.note("scanning: " + problem);
            stable = 0;
            return;
        }
        try {
            double maxStep = preset.adaptTerrain() && CBCAutoTargetConfig.WALKER_TERRAIN.get() ? CBCAutoTargetConfig.WALKER_MAX_STEP.get() : 0;
            double speed = CBCAutoTargetConfig.WALKER_SPEED.get();
            boolean free = FreeGait.NAME.equals(CBCAutoTargetConfig.WALKER_PRESET.get()) && rig.legs().size() >= FreeGait.MIN_LEGS;
            ServerSubLevel hull = SableCompat.getSubLevelForBlock(level, pos);
            V3 com = free && hull != null ? massCentre(hull, pos, facing, SableCompat.structureBodies(level, pos)) : null;
            if (com != null) rig = StandPose.symmetric(rig, com);
            GaitEngine engine = free
                    ? FreeGait.of(rig, preset, speed) : GaitEngine.of(rig, preset, speed);
            Leg[] legs = new Leg[rig.legs().size()];
            List<List<RigBuilder.Bind>> legBinds = new ArrayList<>();
            for (int i = 0; i < legs.length; i++) {
                LegSpec spec = rig.legs().get(i);
                List<RigBuilder.Bind> binds = new ArrayList<>(o.binds().stream().filter(b -> b.slot().equals(spec.slot())).toList());
                binds.sort(Comparator.comparingInt(RigBuilder.Bind::joint));
                legBinds.add(binds);
                int n = spec.joints().size();
                JointDriver[] drivers = new JointDriver[n];
                JointLimiter[] limiters = new JointLimiter[n];
                double[] q = new double[n];
                for (int j = 0; j < n; j++) {
                    drivers[j] = driver(level, binds.get(j));
                    JointSpec js = spec.joints().get(j);
                    q[j] = drivers[j].angle();
                    limiters[j] = new JointLimiter(q[j], js.minAngle(), js.maxAngle(), JointLimiter.Limits.DEFAULT);
                }
                legs[i] = new Leg(new LegKinematics(spec), drivers, limiters, q);
                legs[i].spec = spec;
                legs[i].motors = binds.stream().map(WalkerController::at).toArray(BlockPos[]::new);
                if (engine instanceof FreeGait gait) gait.start(i, legs[i].kin.fk(q).tip());
            }
            fault = null;
            if (!StandPose.tilted(o.rig())) {
                captured |= pose != o.rig();
                pose = o.rig();
            }
            LOG.info("[walker] {}", engine.info());
            if (CBCAutoTargetConfig.WALKER_DEBUG.get()) LOG.info("[walker] rig {}", new GsonBuilder().serializeSpecialFloatingPointValues().create().toJson(rig));
            boolean stick = preset.stickFoot() && CBCAutoTargetConfig.WALKER_STICK.get();
            double force = SableCompat.structureMass(level, pos) * DimensionPhysicsData.getGravity(level).length() * CBCAutoTargetConfig.WALKER_STICK_FORCE.get();
            LOG.info("[walker] stick={} rigid={} force={}", stick, CBCAutoTargetConfig.WALKER_STICK_RIGID.get(), force);
            matchFeet(level, pos, facing, legs);
            offsets = new double[legs.length];
            age = 0;
            bellyAge = 0;
            lifted = 0;
            StancePlanner planner = new StancePlanner(legs.length, maxStep);
            if (maxStep > 0) {
                double[] sx = new double[legs.length], sz = new double[legs.length];
                for (int i = 0; i < legs.length; i++) {
                    sx[i] = engine.stand(i).x();
                    sz[i] = engine.stand(i).z();
                }
                planner.follow(sx, sz, Math.tan(Math.toRadians(CBCAutoTargetConfig.WALKER_MAX_TILT.get())));
            }
            run = new Run(engine, legs, planner, new PlantManager(legs.length, CBCAutoTargetConfig.WALKER_STICK_RIGID.get()), maxStep, stick, force, CBCAutoTargetConfig.WALKER_ASSIST.get(), CBCAutoTargetConfig.WALKER_SPOT.get(), CBCAutoTargetConfig.WALKER_TWIST.get(),
                    maxStep > 0 && CBCAutoTargetConfig.WALKER_BELLY.get() > 0 ? new BellyLift(CBCAutoTargetConfig.WALKER_BELLY.get(), maxStep) : null,
                    SableCompat.structureBodies(level, pos));
            engine.balance(CBCAutoTargetConfig.WALKER_SHIFT.get(), CBCAutoTargetConfig.WALKER_SUPPORT.get(), CBCAutoTargetConfig.WALKER_HOLD.get(), CBCAutoTargetConfig.WALKER_CONTACT.get());
            profile = "";
            try {
                report(level, pos, facing, rig, engine, legs, legBinds);
            } catch (RuntimeException e) {
                LOG.warn("[walker] structure profile not built", e);
            }
            fsm.ready();
        } catch (RuntimeException e) {
            fsm.fail(String.valueOf(e.getMessage()));
        }
    }

    private static void matchFeet(ServerLevel level, BlockPos pos, Direction facing, Leg[] legs) {
        ServerSubLevel hull = SableCompat.getSubLevelForBlock(level, pos);
        if (hull == null) return;
        List<BlockPos> feet = SableCompat.footBlocks(level, pos);
        for (Leg l : legs) {
            Vec3 tip = FootProbe.toWorld(hull, pos, facing, l.kin.fk(l.q).tip());
            double best = FOOT_MATCH;
            for (BlockPos p : feet) {
                FootProbe.Sole s = FootProbe.sole(level, p);
                if (s == null || s.body() == hull || s.world().distanceTo(tip) >= best) continue;
                best = s.world().distanceTo(tip);
                l.foot = p;
            }
        }
    }

    public List<Limb> limbs() {
        Run r = run;
        if (r == null) return null;
        r.plants().releaseAll();
        return Arrays.stream(r.legs()).map(l -> new Limb(l.spec, l.drivers, l.motors, l.foot)).toList();
    }

    private void health() {
        Run r = run;
        if (r == null) return;
        for (Leg l : r.legs())
            for (JointDriver d : l.drivers)
                if (!d.connected()) {
                    fault = "motor " + d.deviceName() + " disconnected";
                    fsm.fail(fault);
                    return;
                }
    }

    public void physicsTick(ServerSubLevel hull, RigidBodyHandle handle, BlockPos pos, double dt) {
        Run r = run;
        if (r == null || !(dt > 0)) return;
        if (fault != null) {
            r.plants().releaseAll();
            return;
        }
        Quaterniond orientation = new Quaterniond(hull.logicalPose().orientation());
        Vector3d u = orientation.transformInverse(new Vector3d(0, 1, 0));
        Direction f = facing;
        Vector3d fw = orientation.transform(new Vector3d(f.getStepX(), 0, f.getStepZ()));
        yaw = Math.toDegrees(Math.atan2(-fw.x, fw.z));
        V3 up = new V3(u.x * f.getStepX() + u.z * f.getStepZ(), u.y, -u.x * f.getStepZ() + u.z * f.getStepX());
        tilt = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, u.y))));
        WalkCommand cmd = command;
        age += dt;
        double limit = CBCAutoTargetConfig.WALKER_LAG.get(), worst = 0;
        boolean free = r.engine() instanceof FreeGait;
        double[] lags = new double[r.legs().length];
        for (int i = 0; i < lags.length; i++) {
            Leg l = r.legs()[i];
            double[] real = new double[l.drivers.length];
            for (int j = 0; j < real.length; j++) real[j] = l.drivers[j].angle();
            V3 foot = l.kin.fk(real).tip();
            if (r.engine() instanceof FreeGait gait) gait.measure(i, foot);
            l.lag = foot.sub(l.kin.fk(l.sent).tip()).len();
            lags[i] = l.lag;
            if (!(free && r.planner().swinging(i))) worst = Math.max(worst, l.lag);
        }
        r.engine().track(lags);
        double wantPace = 1;
        if (age > LAG_WARMUP && limit > 0) {
            lagStall = worst > limit ? lagStall + dt : 0;
            double lo = 0.5 * limit;
            if (worst > lo && lagStall < LAG_STALL_TIMEOUT)
                wantPace = Math.max(LAG_PACE, 1 - (1 - LAG_PACE) * Math.min(1, (worst - lo) / (limit - lo)));
        } else {
            lagStall = 0;
        }
        boolean airborne = false;
        for (int i = 0; i < r.legs().length; i++) airborne |= r.planner().swinging(i);
        double error = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, up.dot(new V3(r.planner().slopeX(), 1, r.planner().slopeZ()).unit())))));
        if (!airborne && r.maxStep() > 0) wantPace = Math.min(wantPace, Math.max(LAG_PACE, Math.min(1, (TILT_STOP - error) / (TILT_STOP - TILT_SLOW))));
        pace += (wantPace - pace) * Math.min(1, PACE_RATE * dt);
        r.engine().pace(pace);
        r.engine().align(r.maxStep() > 0 ? error : Double.POSITIVE_INFINITY);
        boolean[] grounded = new boolean[r.legs().length];
        for (int i = 0; i < grounded.length; i++) grounded[i] = r.legs()[i].grounded;
        r.engine().sense(massCentre(hull, pos, f, r.bodies()), up, grounded);
        GaitEngine.Out[] out = r.engine().step(cmd, dt);
        char expired = r.engine().expired();
        if (expired != '0') LOG.info("[walker] {} lift on timeout: {}", pos, expired == 'c' ? "support leg has no contact" : "low support margin");
        double[] off = terrain(r, hull, handle, pos, f, up, out, !cmd.equals(WalkCommand.ZERO), dt);
        offsets = off;
        double[][] next = new double[r.legs().length][];
        for (int i = 0; i < next.length; i++) {
            Leg l = r.legs()[i];
            l.normal = l.normal.add(up.add(l.slope).unit().sub(l.normal).mul(Math.min(1, NORMAL_RATE * dt))).unit();
            double hump = out[i].tip().y() - r.engine().stand(i).y();
            LegKinematics.Fit fit = l.kin.fit(out[i].tip(), hump, off[i], up, l.normal, l.q);
            l.ik = fit == null ? 'x' : (char) ('0' + fit.step());
            double[] angles = fit == null ? l.q : fit.solution().angles();
            for (double a : angles)
                if (!Double.isFinite(a)) {
                    fault = "angle is not a number, leg " + i;
                    return;
                }
            next[i] = angles;
        }
        for (int i = 0; i < next.length; i++) {
            Leg l = r.legs()[i];
            l.q = next[i];
            for (int j = 0; j < l.drivers.length; j++) {
                l.sent[j] = l.limiters[j].step(next[i][j], dt);
                l.drivers[j].write(l.sent[j]);
            }
        }
    }

    // ponytail: lead uses the current hull velocity and ignores turning; upgrade path is the hull pose integrated to touchdown
    private double spot(ServerLevel level, ServerSubLevel hull, BlockPos pos, Direction facing, V3 up, Run r, int i, GaitEngine.Out[] out, Vector3d vel, double reach, Vec3 from, double[] clear, double dt) {
        GaitEngine.Out o = out[i];
        Leg l = r.legs()[i];
        Vec3 lead = new Vec3(vel.x, 0, vel.z).scale(r.engine().swingLeft(i, o.phase()));
        l.pickAge += dt;
        boolean moved = l.lastLand == null || l.lastLand.sub(o.land()).len() >= SPOT_MOVE;
        if (l.pick == null || (moved && l.pickAge >= SPOT_EVERY) || l.pickAge >= SPOT_STALE) {
            l.pickAge = 0;
            l.lastLand = o.land();
            l.pick = plan(level, hull, pos, facing, up, r, i, out, lead, reach);
        }
        FootPlan.Pick p = l.pick;
        l.spot = p.index();
        double sx = FootPlan.dx(p.index(), r.spot()), sz = FootPlan.dz(p.index(), r.spot());
        r.engine().aim(i, sx, sz);
        l.slope = p.rough() <= FootPlan.FLAT ? new V3(-p.sx(), 0, -p.sz()) : new V3(0, 0, 0);
        clear[i] = Double.NaN;
        if (r.engine().swingProgress(o.phase()) < CLEAR_UNTIL && !Double.isNaN(p.height())) {
            Vec3 end = FootProbe.toWorld(hull, pos, facing, o.land().add(new V3(sx, 0, sz))).add(lead);
            double top = p.height();
            for (double t : new double[]{1.0 / 3, 2.0 / 3}) {
                double g = FootProbe.ground(level, from.add(end.subtract(from).scale(t)), reach, reach);
                if (!Double.isNaN(g)) top = Math.max(top, g);
            }
            if (top > p.height() + 0.1 || top > l.liftY + STEP_UP) clear[i] = top + CLEAR_MARGIN;
        }
        return p.height();
    }

    private FootPlan.Pick plan(ServerLevel level, ServerSubLevel hull, BlockPos pos, Direction facing, V3 up, Run r, int i, GaitEngine.Out[] out, Vec3 lead, double reach) {
        GaitEngine.Out o = out[i];
        Leg l = r.legs()[i];
        double rad = r.spot();
        V3 u = r.engine().stride(i);
        double ulx = u.x(), ulz = u.z(), ul = Math.hypot(ulx, ulz);
        double[] h = new double[FootPlan.CELLS];
        for (int k = 0; k < h.length; k++) {
            V3 at = o.land().add(new V3(FootPlan.dx(k, rad), 0, FootPlan.dz(k, rad)));
            h[k] = FootProbe.placement(level, FootProbe.toWorld(hull, pos, facing, at).add(lead), reach, reach);
        }
        double ref = r.planner().mean();
        boolean turning = command.omega() != 0;
        V3 shift = r.engine().shift(), root = l.kin.root(l.sent);
        double dirX = ul < 1e-9 ? 0 : -ulx / ul, dirZ = ul < 1e-9 ? 0 : -ulz / ul;
        FootPlan.Pick pick = null;
        for (int pass = 0; pass < PLAN_PASSES && (pick == null || !pick.found()); pass++) {
            int mode = pass;
            pick = FootPlan.choose(h, rad, ref, r.maxStep(), dirX, dirZ, c -> {
                V3 at = o.land().add(new V3(FootPlan.dx(c, rad), 0, FootPlan.dz(c, rad)));
                double near = Double.POSITIVE_INFINITY;
                for (int j = 0; j < out.length; j++) {
                    if (j == i) continue;
                    double d = Math.min(flat(at, out[j].tip()), flat(at, out[j].land()));
                    near = Math.min(near, turning ? Math.min(d, flat(at, r.engine().stand(j).sub(shift))) : d);
                }
                if (c != FootPlan.MID && near < FOOT_GAP) return Double.NaN;
                if (mode == PLAN_PASSES - 1) return -flat(at, root);
                double rise = Double.isNaN(ref) || Double.isNaN(h[c]) ? 0 : Math.max(-r.maxStep(), Math.min(r.maxStep(), h[c] - ref));
                V3 lift = up.mul(rise), end = at.add(new V3(ulx, 0, ulz));
                if (!l.kin.reaches(at.add(lift), up, l.q) || mode == 0 && !l.kin.reaches(end.add(lift), up, l.q)) return Double.NaN;
                double slack = 0;
                for (double f : new double[]{0.25, 0.5}) if (l.kin.reaches(end.add(new V3(ulx * f, 0, ulz * f)).add(lift), up, l.q)) slack += 0.5;
                return SPOT_SLACK * slack + SPOT_SPACE * Math.min(1, near / (2 * FOOT_GAP));
            });
        }
        return pick;
    }

    private static boolean maxedOut(Leg l, double off, double maxStep, double stall) {
        if (stall < MAXED_AFTER || l.ik < '3' && off < maxStep - 1e-3 || l.lag >= LIFT_OK) return false;
        for (int j = 0; j < l.q.length; j++)
            if (Math.abs(LegKinematics.wrap(l.q[j] - l.sent[j])) > ANGLE_TOL) return false;
        return true;
    }

    private static double flat(V3 a, V3 b) {
        return Math.hypot(a.x() - b.x(), a.z() - b.z());
    }

    // ponytail: probes a 1-block grid under the plot bounding box plus BELLY_AHEAD blocks along the facing axis; upgrade path is the exact hull outline and velocity-based look-ahead
    private static double clearance(ServerLevel level, ServerSubLevel hull, Direction facing, double margin) {
        var b = hull.getPlot().getBoundingBox();
        double low = Double.POSITIVE_INFINITY;
        if (b.minX() > b.maxX()) return low;
        int ax = facing.getStepX() != 0 ? BELLY_AHEAD : 0, az = facing.getStepZ() != 0 ? BELLY_AHEAD : 0;
        for (int x = b.minX() - ax; x <= b.maxX() + ax; x++)
            for (int z = b.minZ() - az; z <= b.maxZ() + az; z++) {
                Vec3 w = SableCompat.toWorldPos(hull, new Vec3(x + 0.5, b.minY(), z + 0.5));
                double g = FootProbe.ground(level, w, BELLY_ABOVE, margin + 0.5);
                if (!Double.isNaN(g)) low = Math.min(low, w.y - g);
            }
        return low;
    }

    private static V3 massCentre(ServerSubLevel hull, BlockPos pos, Direction facing, List<ServerSubLevel> bodies) {
        double mass = 0, x = 0, y = 0, z = 0;
        for (ServerSubLevel b : bodies) {
            if (b.isRemoved() || b.getMassTracker() == null || b.getMassTracker().getCenterOfMass() == null) continue;
            var c = b.getMassTracker().getCenterOfMass();
            double m = b.getMassTracker().getMass();
            Vec3 w = SableCompat.toWorldPos(b, new Vec3(c.x(), c.y(), c.z()));
            mass += m;
            x += w.x * m;
            y += w.y * m;
            z += w.z * m;
        }
        if (mass <= 0) return null;
        Vec3 d = hull.logicalPose().transformPositionInverse(new Vec3(x / mass, y / mass, z / mass)).subtract(pos.getCenter());
        return new V3(d.x * facing.getStepX() + d.z * facing.getStepZ(), d.y, d.z * facing.getStepX() - d.x * facing.getStepZ());
    }

    private double[] terrain(Run r, ServerSubLevel hull, RigidBodyHandle handle, BlockPos pos, Direction facing, V3 up, GaitEngine.Out[] out, boolean running, double dt) {
        int n = r.legs().length;
        ServerLevel level = hull.getLevel();
        double reach = r.maxStep() + PROBE_MARGIN;
        boolean[] swinging = new boolean[n], contact = new boolean[n];
        double[] ground = new double[n], clear = new double[n], gap = new double[n];
        Arrays.fill(clear, Double.NaN);
        Arrays.fill(gap, Double.NaN);
        FootProbe.Sole[] soles = new FootProbe.Sole[n];
        boolean grounded = false;
        Vector3d vel = r.spot() > 0 && r.maxStep() > 0 && handle.isValid() ? handle.getLinearVelocity(new Vector3d()) : null;
        for (int i = 0; i < n; i++) {
            Leg l = r.legs()[i];
            swinging[i] = out[i].swing();
            ground[i] = Double.NaN;
            if (!swinging[i]) {
                l.pick = null;
                l.lastLand = null;
            }
            soles[i] = l.foot == null ? null : FootProbe.sole(level, l.foot);
            l.grounded = soles[i] == null;
            if (soles[i] == null) continue;
            if (!swinging[i]) l.liftY = soles[i].world().y;
            contact[i] = !Double.isNaN(FootProbe.ground(level, soles[i].world(), CONTACT_ABOVE, CONTACT_BELOW));
            grounded |= contact[i];
            l.grounded = contact[i];
            if (swinging[i] && running && vel != null) {
                ground[i] = spot(level, hull, pos, facing, up, r, i, out, vel, reach, soles[i].world(), clear, dt);
                continue;
            }
            Vec3 at = swinging[i] ? FootProbe.toWorld(hull, pos, facing, out[i].land()) : soles[i].world();
            ground[i] = swinging[i] ? FootProbe.placement(level, at, reach, reach) : FootProbe.ground(level, at, reach, reach);
            if (!swinging[i]) gap[i] = soles[i].world().y - ground[i];
        }
        for (int i = 0; i < n; i++) r.legs()[i].gap = gap[i];
        boolean blocked = false;
        for (int i = 0; i < n; i++)
            blocked |= swinging[i] && soles[i] != null && !Double.isNaN(clear[i]) && soles[i].world().y < clear[i] - CLEAR_MARGIN + LIFT_OK
                    && !maxedOut(r.legs()[i], i < offsets.length ? offsets[i] : 0, r.maxStep(), stallAge);
        stallAge = blocked ? stallAge + dt : 0;
        if (blocked && stallAge >= STALL_TIMEOUT && stallAge - dt < STALL_TIMEOUT) LOG.info("[walker] {} leg did not clear the obstacle in {} s, step continued", pos, STALL_TIMEOUT);
        r.engine().freeze(blocked && stallAge < STALL_TIMEOUT);
        int contactCount = 0;
        for (int i = 0; i < n; i++) if (contact[i]) contactCount++;
        if (airtime < AIR_GRACE && up.y() > TILT_SLOW_COS && contactCount >= 3)
            r.planner().level(up.x() / up.y() - r.planner().slopeX(), up.z() / up.y() - r.planner().slopeZ(), dt);
        boolean[] stuck = new boolean[n];
        double lagMax = 0.5 * CBCAutoTargetConfig.WALKER_LAG.get();
        for (int i = 0; i < n; i++) stuck[i] = lagMax > 0 && r.legs()[i].lag > lagMax;
        boolean[] footed = new boolean[n];
        for (int i = 0; i < n; i++) footed[i] = contact[i] && !(gap[i] > PinRule.MAX_GAP);
        r.planner().twist(gap, footed, stuck, r.twist() * (r.engine().hold() == 'c' ? TWIST_BOOST : 1), dt);
        double[] off = r.planner().step(running, swinging, ground, clear, dt);
        if (r.belly() != null) {
            if (up.y() >= LEVEL_MIN_UP) {
                bellyAge += dt;
                if (bellyAge >= BELLY_EVERY) {
                    lifted = r.belly().step(running ? clearance(level, hull, facing, r.belly().margin()) : Double.POSITIVE_INFINITY, bellyAge);
                    bellyAge = 0;
                }
            }
            for (int i = 0; i < n; i++) off[i] -= lifted;
        }
        if (r.stick()) {
            int firm = 0;
            for (int i = 0; i < n; i++) if (r.planner().stance(i) && contact[i]) firm++;
            boolean safe = firm >= 3;
            for (int i = 0; i < n; i++) {
                Leg l = r.legs()[i];
                double over = soles[i] == null ? Double.NaN : soles[i].world().distanceTo(FootProbe.toWorld(hull, pos, facing, l.kin.root(l.sent))) - l.kin.reach();
                r.plants().update(level, i, r.planner().stance(i), contact[i], safe && !(gap[i] > PinRule.MAX_GAP), over, soles[i], r.force());
            }
        }
        airtime = grounded ? 0 : airtime + dt;
        assisted = 0;
        if (r.assist() > 0 && airtime < AIR_GRACE && contactCount > 0 && handle.isValid()) {
            Vector3d u = hull.logicalPose().orientation().transform(new Vector3d(0, 1, 0));
            Vector3d o = handle.getAngularVelocity(new Vector3d());
            Vector3d ahead = hull.logicalPose().orientation().transform(new Vector3d(facing.getStepX(), 0, facing.getStepZ()));
            V3 front = new V3(ahead.x, 0, ahead.z).unit();
            double gx = r.planner().slopeX(), gz = r.planner().slopeZ();
            V3 goal = new V3(-gx * front.x() + gz * front.z(), 1, -gx * front.z() - gz * front.x()).unit();
            double gain = r.assist() * (contactCount >= 3 ? 1 : 0.35);
            V3 d = HullAssist.spin(new V3(u.x, u.y, u.z), goal, new V3(o.x, o.y, o.z), gain, dt);
            assisted = d.len() / dt;
            if (assisted > 0) handle.addLinearAndAngularVelocity(new Vector3d(), new Vector3d(d.x(), d.y(), d.z()));
        }
        if (grounded && !running && (r.maxStep() > 0 || r.stick() || r.assist() > 0) && (!r.stick() || r.plants().failed()) && handle.isValid()) {
            Vector3d v = handle.getLinearVelocity(new Vector3d());
            double k = Math.min(1, BRAKE_RATE * dt);
            handle.addLinearAndAngularVelocity(new Vector3d(-v.x * k, 0, -v.z * k), new Vector3d());
        }
        return r.maxStep() > 0 ? off : new double[n];
    }
}
