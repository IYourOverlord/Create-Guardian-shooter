package com.yourname.cbcautotarget.walker.runtime;

import com.mojang.logging.LogUtils;
import com.yourname.cbcautotarget.CBCAutoTargetConfig;
import com.yourname.cbcautotarget.compat.SableCompat;
import com.yourname.cbcautotarget.walker.core.GaitEngine;
import com.yourname.cbcautotarget.walker.core.JointLimiter;
import com.yourname.cbcautotarget.walker.core.LegKinematics;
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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.slf4j.Logger;

public final class WalkerController {
    private static final Logger LOG = LogUtils.getLogger();
    private static final int SCAN_EVERY = 10;
    private static final int STABLE_SCANS = 3;
    private static final int MAX_SCANS = 60;
    private static final double ANGLE_TOL = 0.05;
    private static final double POS_TOL = 0.1;
    private static final double REST_SPEED = 0.3;
    private static final V3 BODY_UP = new V3(0, 1, 0);
    private static final double TILT_STOP = 15;
    private static final double TILT_RESUME = 7;

    private static final class Leg {
        final LegKinematics kin;
        final JointDriver[] drivers;
        final JointLimiter[] limiters;
        double[] q;

        Leg(LegKinematics kin, JointDriver[] drivers, JointLimiter[] limiters, double[] q) {
            this.kin = kin;
            this.drivers = drivers;
            this.limiters = limiters;
            this.q = q;
        }
    }

    private record Run(GaitEngine engine, Leg[] legs) {}

    private final WalkerFsm fsm = new WalkerFsm();
    private Rig last;
    private int stable, scans, timer, logTimer;
    private double lastYaw;
    private volatile double yaw, tilt;
    private boolean tilted;
    private String problem = "";
    private WalkerStatus logged = fsm.status();
    private volatile Run run;
    private volatile WalkCommand command = WalkCommand.ZERO;
    private volatile Direction facing = Direction.SOUTH;
    private volatile String fault;

    public WalkerStatus status() {
        return fsm.status();
    }

    public void stop() {
        run = null;
        tilted = false;
        fault = null;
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
            if (CBCAutoTargetConfig.WALKER_DEBUG.get() && (fsm.state() == WalkerStatus.State.READY || fsm.state() == WalkerStatus.State.WALKING) && ++logTimer >= 20) {
                logTimer = 0;
                double y = yaw;
                LOG.info("[walker] {} cmd vx={} omega={} yaw={} dyaw/s={} tilt={}", pos, cmd.vx(), cmd.omega(), y, ((y - lastYaw + 540) % 360) - 180, tilt);
                lastYaw = y;
                probeFeet(level, pos, facing);
            }
        }
        if (!fsm.status().equals(logged)) {
            logged = fsm.status();
            LOG.info("[walker] {} {} {}", pos, logged.state(), logged.reason());
        }
    }

    private void probeFeet(ServerLevel level, BlockPos pos, Direction facing) {
        Run r = run;
        if (r == null) return;
        for (int i = 0; i < r.legs().length; i++) {
            Leg l = r.legs()[i];
            double[] q = new double[l.drivers.length];
            for (int j = 0; j < q.length; j++) q[j] = l.drivers[j].angle();
            LOG.info("[walker] {} foot {} {}", pos, i, FootProbe.probe(level, pos, facing, l.kin.fk(q).tip()));
        }
    }

    private void scanStep(ServerLevel level, BlockPos pos, Direction facing) {
        if (!SynaxisJointDriver.available()) {
            fsm.fail("Synaxis не загружен");
            return;
        }
        if (++scans > MAX_SCANS) {
            fsm.fail("скан не стабилизировался: " + problem);
            return;
        }
        Optional<LegScanner.Result> r = facing.getAxis().isVertical() ? Optional.empty() : LegScanner.scan(level, pos, facing);
        if (facing.getAxis().isVertical()) problem = "Soul должен смотреть горизонтально";
        else if (r.isEmpty()) problem = "корпус ещё не доступен";
        else problem = check(level, r.get());
        if (!problem.isEmpty()) {
            stable = 0;
            last = null;
            fsm.note("сканирование: " + problem.lines().findFirst().orElse(problem));
            return;
        }
        Rig rig = r.get().output().rig();
        boolean same = last != null && last.similar(rig, ANGLE_TOL, POS_TOL);
        stable = same ? stable + 1 : 1;
        if (!same && last != null) problem = "поза меняется между сканами";
        last = rig;
        fsm.note(stable >= STABLE_SCANS ? "сканирование" : "сканирование: " + (problem.isEmpty() ? "ожидание стабильности " + stable + "/" + STABLE_SCANS : problem));
        if (stable >= STABLE_SCANS) build(level, r.get().output());
    }

    private String check(ServerLevel level, LegScanner.Result r) {
        RigBuilder.Output o = r.output();
        if (!r.complete()) return "скан неполный";
        if (o.report().count(LegStatus.OK) != o.report().legs().size() || o.rig().legs().isEmpty()) return o.report().text();
        for (RigBuilder.Bind b : o.binds()) {
            JointDriver d = driver(level, b);
            if (d == null) return "нет мотора " + b.id();
            if (Math.abs(d.speed()) > REST_SPEED) return "мотор " + d.deviceName() + " движется";
        }
        return "";
    }

    private static JointDriver driver(ServerLevel level, RigBuilder.Bind b) {
        String[] c = b.id().substring(b.id().lastIndexOf(':') + 1).split(",");
        BlockEntity be = SableCompat.findBlockEntityInSubLevels(level, new BlockPos(Integer.parseInt(c[0]), Integer.parseInt(c[1]), Integer.parseInt(c[2])));
        return be == null ? null : SynaxisJointDriver.of(be);
    }

    private void build(ServerLevel level, RigBuilder.Output o) {
        Rig rig = o.rig();
        PresetDef preset = Presets.pick(rig.legs().size(), CBCAutoTargetConfig.WALKER_PRESET.get());
        if (preset == null) {
            problem = "нет пресета для ног: " + rig.legs().size();
            fsm.note("сканирование: " + problem);
            stable = 0;
            return;
        }
        try {
            GaitEngine engine = GaitEngine.of(rig, preset, CBCAutoTargetConfig.WALKER_SPEED.get());
            Leg[] legs = new Leg[rig.legs().size()];
            for (int i = 0; i < legs.length; i++) {
                LegSpec spec = rig.legs().get(i);
                List<RigBuilder.Bind> binds = new ArrayList<>(o.binds().stream().filter(b -> b.slot().equals(spec.slot())).toList());
                binds.sort(Comparator.comparingInt(RigBuilder.Bind::joint));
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
            }
            fault = null;
            LOG.info("[walker] {}", engine.info());
            run = new Run(engine, legs);
            fsm.ready();
        } catch (RuntimeException e) {
            fsm.fail(String.valueOf(e.getMessage()));
        }
    }

    private void health() {
        Run r = run;
        if (r == null) return;
        for (Leg l : r.legs())
            for (JointDriver d : l.drivers)
                if (!d.connected()) {
                    fault = "мотор " + d.deviceName() + " отключён";
                    fsm.fail(fault);
                    return;
                }
    }

    public void physicsTick(Quaterniond orientation, double dt) {
        Run r = run;
        if (r == null || fault != null || !(dt > 0)) return;
        Vector3d u = orientation.transformInverse(new Vector3d(0, 1, 0));
        Direction f = facing;
        Vector3d fw = orientation.transform(new Vector3d(f.getStepX(), 0, f.getStepZ()));
        yaw = Math.toDegrees(Math.atan2(-fw.x, fw.z));
        V3 up = new V3(u.x * f.getStepX() + u.z * f.getStepZ(), u.y, -u.x * f.getStepZ() + u.z * f.getStepX());
        tilt = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, u.y))));
        tilted = tilt > (tilted ? TILT_RESUME : TILT_STOP);
        GaitEngine.Out[] out = r.engine().step(tilted ? WalkCommand.ZERO : command, dt);
        double[][] next = new double[r.legs().length][];
        for (int i = 0; i < next.length; i++) {
            LegKinematics.Solution s = r.legs()[i].kin.solve(out[i].tip(), up, r.legs()[i].q);
            if (!s.reached()) s = r.legs()[i].kin.solve(out[i].tip(), BODY_UP, r.legs()[i].q);
            for (double a : s.angles())
                if (!Double.isFinite(a)) {
                    fault = "угол не число, нога " + i;
                    return;
                }
            next[i] = s.reached() ? s.angles() : r.legs()[i].q;
        }
        for (int i = 0; i < next.length; i++) {
            Leg l = r.legs()[i];
            l.q = next[i];
            for (int j = 0; j < l.drivers.length; j++) l.drivers[j].write(l.limiters[j].step(next[i][j], dt));
        }
    }
}
