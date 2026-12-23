package com.yourname.cbcautotarget.walker.runtime;

import com.mojang.logging.LogUtils;
import com.yourname.cbcautotarget.CBCAutoTargetConfig;
import com.yourname.cbcautotarget.compat.SableCompat;
import com.yourname.cbcautotarget.walker.core.CarryPose;
import com.yourname.cbcautotarget.walker.core.LegKinematics;
import com.yourname.cbcautotarget.walker.core.V3;
import com.yourname.cbcautotarget.walker.core.WalkGait;
import com.yourname.cbcautotarget.walker.model.JointSpec;
import com.yourname.cbcautotarget.walker.model.LegSlot;
import com.yourname.cbcautotarget.walker.model.Side;
import com.yourname.cbcautotarget.walker.model.WalkCommand;
import com.yourname.cbcautotarget.walker.terrain.FootProbe;
import dev.ryanhcode.sable.api.physics.constraint.FixedConstraintConfiguration;
import dev.ryanhcode.sable.api.physics.constraint.FreeConstraintConfiguration;
import dev.ryanhcode.sable.api.physics.constraint.PhysicsConstraintHandle;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.platform.SableEventPlatform;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.slf4j.Logger;

public final class CarryTest {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String KEY = "WalkerPin";
    private static final double PREPARE_MIN = 3;
    private static final double PREPARE_TURN = 1;
    private static final double PREPARE_SPEED = 0.5;
    private static final double GROUND_SEARCH = 16;
    private static final double STAND_ADAPT = 1.5;
    private static final double SHRINK = 0.2;
    private static final double SKIN = 0.05;
    private static final double PUSH_STEP = 0.25;
    private static final double PUSH_MAX = 2;
    private static final List<CarryTest> PENDING = new ArrayList<>();
    private static final Map<UUID, CarryTest> OWNERS = new HashMap<>();
    private static boolean hooked;

    private enum Mode { IDLE, PREPARE, WALK, STAND, REFUSED }

    private static final class Part {
        final UUID id;
        final Vector3d anchor;
        final List<Vector3d> points = new ArrayList<>();
        CarryPose.Pose rel, world, next;
        final Vector3d linear = new Vector3d(), angular = new Vector3d();
        int leg = -1, joint;
        PhysicsConstraintHandle handle;

        Part(UUID id, Vector3d anchor, CarryPose.Pose world) {
            this.id = id;
            this.anchor = anchor;
            this.world = world;
        }
    }

    private static final class Limb {
        final WalkerController.Limb walker;
        final V3[] axes, points;
        final double[] from, to;
        double[] q;

        Limb(WalkerController.Limb walker) {
            this.walker = walker;
            int n = walker.drivers().length;
            axes = new V3[n];
            points = new V3[n];
            from = new double[n];
            to = new double[n];
        }

        double[] angles(double k) {
            double[] q = new double[from.length];
            for (int j = 0; j < q.length; j++) {
                JointSpec s = walker.spec().joints().get(j);
                q[j] = CarryPose.blend(from[j], to[j], s.minAngle(), s.maxAngle(), k);
            }
            return q;
        }

        double[] turned(double[] q) {
            double[] d = new double[q.length];
            for (int j = 0; j < q.length; j++) d[j] = q[j] - walker.spec().joints().get(j).zeroAngle();
            return d;
        }
    }

    private final List<Part> parts = new ArrayList<>();
    private final List<Limb> limbs = new ArrayList<>();
    private final List<PhysicsConstraintHandle> noContacts = new ArrayList<>();
    private CarryPose.Pose from, stand;
    private Vector3d arm;
    private WalkGait gait;
    private double course;
    private volatile WalkCommand command = WalkCommand.ZERO;
    private String said = "", source = "", heard;
    private ServerLevel level;
    private Mode mode = Mode.IDLE;
    private String reason = "";
    private double t, prepare, drift, logAge;
    private boolean changed;

    public boolean takeChanged() {
        boolean c = changed;
        changed = false;
        return c;
    }

    public boolean moving() {
        return mode == Mode.PREPARE || mode == Mode.WALK || mode == Mode.STAND;
    }

    public String status() {
        return switch (mode) {
            case IDLE -> "";
            case PREPARE -> "подготовка";
            case WALK -> !gait.stop().isEmpty() ? "ходьба: " + gait.stop() : command.equals(WalkCommand.ZERO) ? "ходьба: нет команды" : "ходьба";
            case STAND -> "стоянка";
            case REFUSED -> "отказ: " + reason;
        };
    }

    public void command(WalkCommand cmd, String from) {
        command = cmd;
        source = from;
    }

    public void draw(ServerLevel in) {
        if (mode != Mode.WALK || !CBCAutoTargetConfig.WALKER_DEBUG.get() || in.getGameTime() % 4 != 0) return;
        for (int i = 0; i < limbs.size(); i++) {
            particle(in, ParticleTypes.HAPPY_VILLAGER, gait.foot(i));
            if (gait.target(i) != null) particle(in, ParticleTypes.FLAME, gait.target(i));
        }
        if (!gait.stop().isEmpty()) particle(in, ParticleTypes.ANGRY_VILLAGER, gait.origin().add(new V3(0, 3, 0)));
    }

    private static void particle(ServerLevel in, ParticleOptions type, V3 at) {
        in.sendParticles(type, at.x(), at.y() + 0.1, at.z(), 1, 0, 0, 0, 0);
    }

    public static boolean ledByOther(UUID body, CarryTest self) {
        CarryTest owner = OWNERS.get(body);
        return owner != null && owner != self;
    }

    public void physicsTick(ServerSubLevel hull, BlockPos pos, Direction facing, WalkerController walker, double dt) {
        level = hull.getLevel();
        if (mode == Mode.REFUSED) return;
        if (mode == Mode.STAND) {
            if (command.equals(WalkCommand.ZERO) || walker.limbs() == null) {
                if (parts.stream().anyMatch(p -> p.handle == null || !p.handle.isValid())) pin();
                return;
            }
            release(level);
        }
        if (mode == Mode.IDLE) {
            List<WalkerController.Limb> found = walker.limbs();
            if (found == null) return;
            begin(hull, pos, facing, found);
        }
        if (mode != Mode.PREPARE && mode != Mode.WALK) return;
        if (!drive(dt)) {
            LOG.warn("[carry] {} тело пропало, перенос прерван", pos);
            stop();
            return;
        }
        if (!hooked) {
            hooked = true;
            SableEventPlatform.INSTANCE.onPostPhysicsTick((system, step) -> {
                List<CarryTest> now = List.copyOf(PENDING);
                PENDING.clear();
                now.forEach(c -> c.afterStep(step));
            });
        }
        PENDING.add(this);
    }

    private void refuse(String why) {
        stop();
        mode = Mode.REFUSED;
        reason = why;
        LOG.info("[carry] отказ: {}", why);
    }

    private static V3 plot(Direction facing, V3 v) {
        return new V3(v.x() * facing.getStepX() - v.z() * facing.getStepZ(), v.y(), v.x() * facing.getStepZ() + v.z() * facing.getStepX());
    }

    private void begin(ServerSubLevel hull, BlockPos pos, Direction facing, List<WalkerController.Limb> found) {
        Quaterniond tilted = new Quaterniond(hull.logicalPose().orientation());
        Vector3d f = tilted.transform(new Vector3d(facing.getStepX(), 0, facing.getStepZ()));
        f.y = 0;
        if (f.lengthSquared() < 1e-6) {
            refuse("машина смотрит вертикально");
            return;
        }
        f.normalize();
        Vector3d center = new Vector3d(hull.logicalPose().position());
        Vector3d rp = new Vector3d(hull.logicalPose().rotationPoint());
        Vec3 soul = pos.getCenter();
        arm = new Vector3d(soul.x, soul.y, soul.z).sub(rp);
        from = new CarryPose.Pose(center, tilted);
        for (ServerSubLevel body : SableCompat.structureBodies(level, pos)) {
            if (ledByOther(body.getUniqueId(), this)) {
                refuse("конструкцию уже ведёт другой блок");
                return;
            }
            parts.add(new Part(body.getUniqueId(), new Vector3d(body.logicalPose().rotationPoint()),
                    new CarryPose.Pose(new Vector3d(body.logicalPose().position()), new Quaterniond(body.logicalPose().orientation()))));
        }
        for (Part p : parts) {
            p.rel = CarryPose.relative(from, p.world);
            sample(p);
        }

        Quaterniond upright = new Quaterniond().rotationY(Math.atan2(f.x, f.z) - Math.atan2(facing.getStepX(), facing.getStepZ()));
        Vector3d soulNow = tilted.transform(new Vector3d(arm)).add(center);
        double[] ground = new double[found.size()], heights = new double[found.size()];
        for (int i = 0; i < ground.length; i++) {
            V3 tip = found.get(i).spec().tip(), flat = plot(facing, new V3(tip.x(), 0, tip.z()));
            Vector3d at = upright.transform(new Vector3d(flat.x(), 0, flat.z())).add(soulNow);
            ground[i] = FootProbe.ground(level, new Vec3(at.x, at.y, at.z), 0, GROUND_SEARCH);
            if (Double.isNaN(ground[i])) {
                refuse("под стопой нет земли");
                return;
            }
            heights[i] = ground[i] - tip.y();
        }
        double height = CarryPose.median(heights);

        course = Math.atan2(f.z, f.x);
        V3 origin = new V3(soulNow.x, height, soulNow.z);
        LegKinematics[] kin = new LegKinematics[ground.length];
        V3[] home = new V3[ground.length], feet = new V3[ground.length];
        double[][] angles = new double[ground.length][];
        int[] group = new int[ground.length];
        double longest = PREPARE_MIN;
        for (int i = 0; i < ground.length; i++) {
            WalkerController.Limb w = found.get(i);
            Limb limb = new Limb(w);
            V3 tip = w.spec().tip();
            double y = ground[i] - height;
            double[] zero = w.spec().joints().stream().mapToDouble(JointSpec::zeroAngle).toArray();
            kin[i] = new LegKinematics(w.spec());
            LegKinematics.Solution s = kin[i].solve(new V3(tip.x(), y, tip.z()), new V3(0, 1, 0), zero);
            if (!s.reached() || Math.abs(y - tip.y()) > STAND_ADAPT) {
                refuse("стопа не достаёт до земли");
                return;
            }
            LegSlot slot = w.spec().slot();
            group[i] = (slot.index() + (slot.side() == Side.RIGHT ? 1 : 0)) & 1;
            home[i] = new V3(tip.x(), y, tip.z());
            feet[i] = origin.add(WalkGait.turn(home[i], course));
            angles[i] = s.angles();
            int n = limb.from.length;
            for (int j = 0; j < n; j++) {
                JointSpec spec = w.spec().joints().get(j);
                V3 point = plot(facing, spec.point());
                limb.axes[j] = plot(facing, spec.axis());
                limb.points[j] = point.add(new V3(arm.x, arm.y, arm.z));
                limb.from[j] = w.drivers()[j].angle();
                limb.to[j] = s.angles()[j];
            }
            double[] end = limb.angles(1);
            limb.q = end;
            for (int j = 0; j < n; j++) longest = Math.max(longest, Math.abs(end[j] - limb.from[j]) / PREPARE_TURN);
            for (int j = 0; j < n; j++) {
                ServerSubLevel body = w.foot() == null ? null : SableCompat.getSubLevelForBlock(level, j + 1 < n ? w.motors()[j + 1] : w.foot());
                Part part = body == null || body == hull ? null : parts.stream().filter(p -> p.id.equals(body.getUniqueId()) && p.leg < 0).findFirst().orElse(null);
                if (part == null) {
                    refuse("не определены тела ноги " + (i + 1));
                    return;
                }
                part.leg = i;
                part.joint = j;
            }
            limbs.add(limb);
        }

        Vector3d soulThen = new Vector3d(soulNow.x, height, soulNow.z);
        stand = new CarryPose.Pose(new Vector3d(soulThen).sub(upright.transform(new Vector3d(arm))), upright);
        prepare = Math.max(longest, center.distance(stand.pos()) / PREPARE_SPEED);
        for (Part p : parts)
            if (blocked(p, target(p, prepare))) {
                refuse("нет места для стойки");
                return;
            }

        gait = new WalkGait(kin, home, group, origin, course, feet, angles,
                CBCAutoTargetConfig.WALKER_SPEED.get(), CBCAutoTargetConfig.WALKER_MAX_STEP.get());
        for (Part p : parts) OWNERS.put(p.id, this);
        disableContacts();
        mode = Mode.PREPARE;
        t = 0;
        drift = 0;
        logAge = 0;
        LOG.info("[carry] {} подготовка {} с: тел {}, в ногах {}", pos, prepare, parts.size(), parts.stream().filter(p -> p.leg >= 0).count());
    }

    private double progress(double time) {
        double k = Math.max(0, Math.min(1, time / prepare));
        return k * k * (3 - 2 * k);
    }

    private CarryPose.Pose target(Part p, double time) {
        double k = progress(time);
        return pose(p, new CarryPose.Pose(new Vector3d(from.pos()).lerp(stand.pos(), k), new Quaterniond(from.rot()).slerp(stand.rot(), k)));
    }

    private CarryPose.Pose walking(V3 origin, double heading) {
        Quaterniond rot = new Quaterniond().rotationY(course - heading).mul(stand.rot());
        return new CarryPose.Pose(new Vector3d(origin.x(), origin.y(), origin.z()).sub(rot.transform(new Vector3d(arm))), rot);
    }

    private CarryPose.Pose pose(Part p, CarryPose.Pose hull) {
        if (p.leg < 0) return CarryPose.absolute(hull, p.rel);
        Limb l = limbs.get(p.leg);
        return CarryPose.absolute(hull, CarryPose.link(p.rel, l.axes, l.points, l.turned(l.from), l.turned(l.q), p.joint));
    }

    private boolean clear(V3 origin, double heading) {
        CarryPose.Pose hull = walking(origin, heading);
        double floor = floor();
        return parts.stream().noneMatch(p -> {
            double over = p.leg < 0 ? Double.NEGATIVE_INFINITY : floor;
            int next = hits(p, pose(p, hull), over);
            return next > 0 && next > hits(p, p.world, over);
        });
    }

    private boolean fitsLeg(int i, double[] angles, V3 origin, double heading) {
        Limb limb = limbs.get(i);
        double[] was = limb.q;
        limb.q = angles;
        CarryPose.Pose hull = walking(origin, heading);
        double floor = floor();
        boolean free = parts.stream().noneMatch(p -> p.leg == i && hits(p, pose(p, hull), floor) > 0);
        limb.q = was;
        return free;
    }

    private double floor() {
        double y = -Double.MAX_VALUE;
        for (int i = 0; i < limbs.size(); i++)
            if (!gait.swinging(i)) y = Math.max(y, gait.foot(i).y());
        return y + CBCAutoTargetConfig.WALKER_MAX_STEP.get() + SKIN;
    }

    private void sample(Part p) {
        ServerSubLevel body = body(p.id);
        if (body == null) return;
        var b = body.getPlot().getBoundingBox();
        if (b.minX() > b.maxX()) return;
        for (BlockPos at : BlockPos.betweenClosed(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ())) {
            VoxelShape shape = level.getBlockState(at).getCollisionShape(level, at);
            if (shape.isEmpty()) continue;
            var box = shape.bounds().move(at).deflate(SKIN);
            for (int i = 0; i < 8; i++)
                p.points.add(new Vector3d((i & 1) == 0 ? box.minX : box.maxX, (i & 2) == 0 ? box.minY : box.maxY, (i & 4) == 0 ? box.minZ : box.maxZ).sub(p.anchor));
            var c = box.getCenter();
            p.points.add(new Vector3d(c.x, c.y, c.z).sub(p.anchor));
        }
    }

    // ponytail: nine points per block, so a pane thinner than their spacing can slip through, and anything up to max_step above the feet is ignored for legs; upgrade path is an oriented box overlap per block
    private int hits(Part p, CarryPose.Pose pose, double over) {
        int n = 0;
        Vector3d w = new Vector3d();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (Vector3d point : p.points) {
            pose.rot().transform(point, w).add(pose.pos());
            at.set(w.x, w.y, w.z);
            VoxelShape shape = level.getBlockState(at).getCollisionShape(level, at);
            if (shape.isEmpty()) continue;
            var box = shape.bounds().move(at);
            if (box.maxY > over && box.contains(w.x, w.y, w.z)) n++;
        }
        return n;
    }

    private ServerSubLevel body(UUID id) {
        SubLevelContainer container = SubLevelContainer.getContainer(level);
        return container != null && container.getSubLevel(id) instanceof ServerSubLevel s && !s.isRemoved() ? s : null;
    }

    // ponytail: only the corners of each body's plot box are tested, so a block thinner than a body can slip between them; upgrade path is a per-block sweep
    private boolean blocked(Part p, CarryPose.Pose pose) {
        ServerSubLevel body = body(p.id);
        if (body == null) return false;
        var b = body.getPlot().getBoundingBox();
        if (b.minX() > b.maxX()) return false;
        for (int i = 0; i < 8; i++) {
            Vector3d corner = new Vector3d((i & 1) == 0 ? b.minX() + SHRINK : b.maxX() + 1 - SHRINK,
                    (i & 2) == 0 ? b.minY() + SHRINK : b.maxY() + 1 - SHRINK,
                    (i & 4) == 0 ? b.minZ() + SHRINK : b.maxZ() + 1 - SHRINK);
            Vector3d w = pose.rot().transform(corner.sub(p.anchor)).add(pose.pos());
            BlockPos at = BlockPos.containing(w.x, w.y, w.z);
            VoxelShape shape = level.getBlockState(at).getCollisionShape(level, at);
            if (!shape.isEmpty() && shape.bounds().move(at).contains(w.x, w.y, w.z)) return true;
        }
        return false;
    }

    private static void place(ServerSubLevel body, Vector3d position, Quaterniond rotation, Vector3d linear, Vector3d angular) {
        RigidBodyHandle handle = RigidBodyHandle.of(body);
        if (handle == null || !handle.isValid()) return;
        handle.teleport(position, rotation);
        handle.addLinearAndAngularVelocity(linear.sub(handle.getLinearVelocity(new Vector3d())), angular.sub(handle.getAngularVelocity(new Vector3d())));
    }

    private boolean drive(double dt) {
        for (Part p : parts) if (body(p.id) == null) return false;
        if (mode == Mode.PREPARE) {
            double soon = Math.min(prepare, t + dt), k = progress(soon);
            for (Limb l : limbs) l.q = l.angles(k);
            for (Part p : parts) p.next = target(p, soon);
        } else {
            String now = String.format(java.util.Locale.ROOT, "vx=%.0f vz=%.0f omega=%.0f (%s)", command.vx(), command.vz(), command.omega(), source);
            if (!now.equals(heard)) {
                heard = now;
                LOG.info("[carry] команда {}", now);
            }
            double maxStep = CBCAutoTargetConfig.WALKER_MAX_STEP.get() + 0.5;
            gait.step(command, dt, (x, y, z) -> FootProbe.placement(level, new Vec3(x, y, z), maxStep, maxStep), new WalkGait.Room() {
                @Override
                public boolean free(V3 origin, double heading) {
                    return clear(origin, heading);
                }

                @Override
                public boolean leg(int i, double[] angles, V3 origin, double heading) {
                    return fitsLeg(i, angles, origin, heading);
                }
            });
            for (int i = 0; i < limbs.size(); i++) limbs.get(i).q = gait.angles(i);
            CarryPose.Pose hull = walking(gait.origin(), gait.heading());
            for (Part p : parts) p.next = pose(p, hull);
            if (!gait.stop().equals(said)) {
                said = gait.stop();
                LOG.info("[carry] {}", said.isEmpty() ? "движение продолжено" : "остановка: " + said);
            }
        }
        for (Part p : parts) {
            Vector3d rp = new Vector3d(body(p.id).logicalPose().rotationPoint());
            p.linear.set(CarryPose.origin(p.next, rp, p.anchor).sub(CarryPose.origin(p.world, rp, p.anchor)).div(dt));
            Quaterniond turn = p.next.rot().mul(new Quaterniond(p.world.rot()).conjugate(), new Quaterniond());
            p.angular.set(turn.x, turn.y, turn.z).mul((turn.w < 0 ? -2 : 2) / dt);
        }
        apply();
        return true;
    }

    private void apply() {
        for (Part p : parts) {
            ServerSubLevel body = body(p.id);
            Vector3d at = CarryPose.origin(p.world, body.logicalPose().rotationPoint(), p.anchor);
            place(body, at, p.world.rot(), new Vector3d(p.linear), new Vector3d(p.angular));
        }
        for (Limb l : limbs)
            for (int j = 0; j < l.q.length; j++) l.walker.drivers()[j].write(l.q[j]);
    }

    private void afterStep(double dt) {
        if (mode != Mode.PREPARE && mode != Mode.WALK) return;
        for (Part p : parts) if (body(p.id) == null) return;
        for (Part p : parts) {
            ServerSubLevel body = body(p.id);
            Vector3d planned = CarryPose.origin(p.next, body.logicalPose().rotationPoint(), p.anchor);
            drift = Math.max(drift, planned.distance(body.logicalPose().position()));
            p.world = p.next;
        }
        apply();
        logAge += dt;
        if (mode == Mode.PREPARE) {
            t = Math.min(prepare, t + dt);
            if (t >= prepare) {
                mode = Mode.WALK;
                said = "";
                heard = null;
                LOG.info("[carry] стойка принята, отклонение после шага={}", drift);
                drift = 0;
            }
        } else {
            changed = true;
            if (logAge >= 1) {
                if (CBCAutoTargetConfig.WALKER_DEBUG.get()) LOG.info("[carry] корпус {} отклонение после шага={}", gait.origin(), drift);
                logAge = 0;
                drift = 0;
            }
        }
    }

    private void disableContacts() {
        removeAll(noContacts);
        for (int i = 0; i < parts.size(); i++)
            for (int k = i + 1; k < parts.size(); k++) {
                ServerSubLevel a = body(parts.get(i).id), b = body(parts.get(k).id);
                if (a == null || b == null) continue;
                PhysicsConstraintHandle h = SubLevelPhysicsSystem.get(level).getPipeline().addConstraint(a, b, new FreeConstraintConfiguration(
                        new Vector3d(a.logicalPose().rotationPoint()), new Vector3d(b.logicalPose().rotationPoint()), new Quaterniond()));
                h.setContactsEnabled(false);
                noContacts.add(h);
            }
    }

    private static void removeAll(List<PhysicsConstraintHandle> handles) {
        for (PhysicsConstraintHandle h : handles)
            if (h.isValid()) h.remove();
        handles.clear();
    }

    private void pin() {
        for (Part p : parts) if (body(p.id) == null || ledByOther(p.id, this)) return;
        unpin();
        for (Part p : parts) {
            ServerSubLevel body = body(p.id);
            OWNERS.put(p.id, this);
            Vector3d rp = new Vector3d(body.logicalPose().rotationPoint());
            place(body, CarryPose.origin(p.world, rp, p.anchor), p.world.rot(), new Vector3d(), new Vector3d());
            p.handle = SubLevelPhysicsSystem.get(level).getPipeline().addConstraint(null, body, new FixedConstraintConfiguration(p.world.pos(), p.anchor, p.world.rot()));
        }
        disableContacts();
        LOG.info("[carry] закреплено тел: {}", parts.size());
    }

    private void unpin() {
        for (Part p : parts) {
            if (p.handle != null && p.handle.isValid()) p.handle.remove();
            p.handle = null;
        }
    }

    public void stop() {
        PENDING.remove(this);
        OWNERS.values().removeIf(c -> c == this);
        unpin();
        removeAll(noContacts);
        limbs.clear();
        if (mode == Mode.WALK) mode = Mode.STAND;
        gait = null;
        if (mode != Mode.STAND) {
            parts.clear();
            mode = Mode.IDLE;
        }
    }

    private Vector3d clearPush() {
        Vector3d[] ways = {new Vector3d(0, 1, 0), new Vector3d(1, 0, 0), new Vector3d(-1, 0, 0), new Vector3d(0, 0, 1), new Vector3d(0, 0, -1), new Vector3d(0, -1, 0)};
        for (double d = 0; d <= PUSH_MAX; d += PUSH_STEP)
            for (Vector3d way : ways) {
                Vector3d push = new Vector3d(way).mul(d);
                if (parts.stream().noneMatch(p -> body(p.id) != null && blocked(p, moved(body(p.id), p.anchor, push)))) return push;
            }
        return new Vector3d();
    }

    private static CarryPose.Pose moved(ServerSubLevel body, Vector3d anchor, Vector3d push) {
        Vector3d rp = new Vector3d(body.logicalPose().rotationPoint());
        Quaterniond rot = new Quaterniond(body.logicalPose().orientation());
        return new CarryPose.Pose(rot.transform(new Vector3d(anchor).sub(rp)).add(body.logicalPose().position()).add(push), rot);
    }

    public boolean release(ServerLevel in) {
        if (mode == Mode.IDLE) return false;
        level = in;
        if (!parts.isEmpty()) {
            unpin();
            Vector3d push = clearPush();
            for (Part p : parts) {
                ServerSubLevel body = body(p.id);
                if (body != null) place(body, new Vector3d(body.logicalPose().position()).add(push), new Quaterniond(body.logicalPose().orientation()), new Vector3d(), new Vector3d());
            }
            LOG.info("[carry] отпущено, сдвиг {}", push.length());
        }
        mode = Mode.IDLE;
        stop();
        return true;
    }

    public void save(CompoundTag tag) {
        if (mode != Mode.STAND && mode != Mode.WALK) return;
        ListTag list = new ListTag();
        for (Part p : parts) {
            CompoundTag c = new CompoundTag();
            c.putUUID("Id", p.id);
            double[] v = {p.anchor.x, p.anchor.y, p.anchor.z, p.world.pos().x, p.world.pos().y, p.world.pos().z,
                    p.world.rot().x, p.world.rot().y, p.world.rot().z, p.world.rot().w};
            for (int i = 0; i < v.length; i++) c.putDouble("V" + i, v[i]);
            list.add(c);
        }
        tag.put(KEY, list);
    }

    public void load(CompoundTag tag) {
        if (!tag.contains(KEY, Tag.TAG_LIST)) return;
        mode = Mode.IDLE;
        stop();
        for (Tag entry : tag.getList(KEY, Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) entry;
            double[] v = new double[10];
            for (int i = 0; i < v.length; i++) v[i] = c.getDouble("V" + i);
            parts.add(new Part(c.getUUID("Id"), new Vector3d(v[0], v[1], v[2]),
                    new CarryPose.Pose(new Vector3d(v[3], v[4], v[5]), new Quaterniond(v[6], v[7], v[8], v[9]))));
        }
        if (!parts.isEmpty()) mode = Mode.STAND;
    }
}
