package com.yourname.cbcautotarget.walker.runtime;

import com.mojang.logging.LogUtils;
import com.yourname.cbcautotarget.CBCAutoTargetConfig;
import com.yourname.cbcautotarget.ModBlocks;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.ticket.SubLevelLoadingTicketType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import com.yourname.cbcautotarget.compat.SableCompat;
import com.yourname.cbcautotarget.walker.core.CarryPose;
import com.yourname.cbcautotarget.walker.core.LegKinematics;
import com.yourname.cbcautotarget.walker.core.SurfaceRoute;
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
import java.util.HashSet;
import java.util.Set;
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
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.slf4j.Logger;

public final class CarryTest {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String KEY = "WalkerPin";
    private static final String FRAME = "WalkerFrame";
    private static final double LEVEL = 0.99;
    private static final double PREPARE_MIN = 3;
    private static final double PREPARE_TURN = 1;
    private static final double PREPARE_SPEED = 0.5;
    private static final double GROUND_SEARCH = 16;
    private static final double STAND_ADAPT = 1.5;
    private static final double SHRINK = 0.2;
    private static final double SKIN = 0.05;
    private static final double PUSH_STEP = 0.25;
    private static final double PUSH_MAX = 2;
    private static final int ROUTE_BUDGET = 100;
    private static final int CHECK = 10;
    private static final int DAMAGE_CHECKS = 3;
    private static final double FOREIGN = 4;
    private static final double MARGIN = 1;
    private static final double REACH = 3;
    private static final double SOLE = 0.15;
    private static final SubLevelLoadingTicketType<BlockPos> TICKET = SubLevelLoadingTicketType.create(
            ResourceLocation.fromNamespaceAndPath("cbc_autotarget", "walker"), BlockPos.CODEC);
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
        long shape;
        double mass;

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
        boolean air;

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

    private record Obstacle(AABB box, double margin) {}

    private final List<Obstacle> obstacles = new ArrayList<>();
    private final List<Part> parts = new ArrayList<>();
    private final List<Limb> limbs = new ArrayList<>();
    private final List<PhysicsConstraintHandle> noContacts = new ArrayList<>();
    private CarryPose.Pose from, stand;
    private Vector3d arm;
    private WalkGait gait;
    private Quaterniond base;
    private V3[] home;
    private CompoundTag frame;
    private SurfaceRoute route;
    private BlockPos destination;
    private List<SurfaceRoute.Node> shown;
    private volatile WalkCommand command = WalkCommand.ZERO;
    private String said = "", source = "", heard;
    private ServerLevel level;
    private Mode mode = Mode.IDLE;
    private String reason = "";
    private double t, prepare, drift, logAge;
    private boolean changed, held, loaded, foreign, waiting;
    private long checked, gathered;
    private int damaged;
    private final long[] spent = new long[5];

    public boolean takeChanged() {
        boolean c = changed;
        changed = false;
        return c;
    }

    public boolean moving() {
        return mode == Mode.PREPARE || mode == Mode.WALK || mode == Mode.STAND;
    }

    public boolean climbed() {
        return mode == Mode.WALK && gait != null ? gait.up().y() <= LEVEL : mode == Mode.STAND && tilted();
    }

    public String status() {
        return switch (mode) {
            case IDLE -> "";
            case PREPARE -> "preparing";
            case WALK -> held ? "parked: " + reason : route != null && !manual() ? route.status() + (gait.stop().isEmpty() ? "" : ", " + gait.stop()) : !gait.stop().isEmpty() ? "walking: " + gait.stop() : command.equals(WalkCommand.ZERO) ? "walking: no command" : "walking";
            case STAND -> waiting ? "parked: waiting for all bodies" : reason.isEmpty() ? "parked" : "parked: " + reason;
            case REFUSED -> "refused: " + reason;
        };
    }

    public void command(WalkCommand cmd, String from) {
        command = cmd;
        source = from;
        if (manual()) unhalt();
    }

    public static void register() {}

    public void halt(String why) {
        if (!moving()) return;
        held = true;
        reason = why;
        changed = true;
    }

    public void unhalt() {
        if (!held) return;
        held = false;
        reason = "";
        changed = true;
    }

    public boolean takeForeign() {
        boolean f = foreign;
        foreign = false;
        return f;
    }

    public void keepLoaded(ServerLevel in, BlockPos soul) {
        if (in.getGameTime() % 20 != 0 || mode == Mode.STAND && !held) return;
        boolean travelling = mode == Mode.PREPARE || mode == Mode.WALK && !held && (manual() || route != null && !route.arrived());
        forceLoad(in, soul, travelling && CBCAutoTargetConfig.WALKER_FORCE_LOAD.get());
    }

    public void forceLoad(ServerLevel in, BlockPos soul, boolean on) {
        ServerSubLevel hull = SableCompat.getSubLevelForBlock(in, soul);
        if (hull == null || !(SubLevelContainer.getContainer(in) instanceof ServerSubLevelContainer c)) return;
        if (on) c.addForceLoadTicket(hull, TICKET, soul);
        else c.removeForceLoadTicket(hull, TICKET, soul);
    }

    private boolean manual() {
        return source.equals("chair") && !command.equals(WalkCommand.ZERO);
    }

    public void destination(BlockPos to) {
        destination = to;
    }

    public void plan(ServerLevel in) {
        BlockPos to = destination;
        if (to == null || mode != Mode.WALK) {
            route = null;
            return;
        }
        if (route == null) route = route(in);
        if (route == null) return;
        String before = route.reason();
        route.goal(to.getX(), to.getY(), to.getZ());
        long from = System.nanoTime();
        route.plan(gait.origin(), gait.up(), gait.supports(), ROUTE_BUDGET);
        mark(3, from);
        if (route.path() != shown) {
            shown = route.path();
            if (CBCAutoTargetConfig.WALKER_DEBUG.get() && !shown.isEmpty()) LOG.info("[carry] route [{}] {} -> {}: {}", route.shape(), gait.origin(), to,
                    shown.stream().map(n -> n.x() + "," + n.y() + "," + n.z() + "," + n.face()).toList());
            if (CBCAutoTargetConfig.WALKER_DEBUG.get() && !shown.isEmpty()) LOG.info("[carry] terrain up={} {}", gait.up(), route.terrain());
        }
        if (!route.reason().equals(before) && !route.reason().isEmpty()) LOG.info("[carry] {}", route.status());
    }

    private SurfaceRoute route(ServerLevel in) {
        Part core = parts.stream().filter(p -> p.leg < 0).findFirst().orElse(null);
        ServerSubLevel body = core == null ? null : body(core.id);
        if (body == null) return null;
        var box = body.getPlot().getBoundingBox();
        double stand = 0, reach = 0;
        for (V3 h : home) {
            stand -= h.y() / home.length;
            reach += (Math.abs(h.x()) + Math.abs(h.z())) / (2 * home.length);
        }
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        return new SurfaceRoute((x, y, z) -> {
            var chunk = in.getChunkSource().getChunkNow(x >> 4, z >> 4);
            if (chunk == null) return SurfaceRoute.UNKNOWN;
            return FootProbe.cell(in, at.set(x, y, z), chunk.getBlockState(at));
        }, stand, Math.max(box.maxX() - box.minX(), box.maxZ() - box.minZ()) / 2, (int) Math.max(1, Math.round(reach)),
                (int) Math.round(CBCAutoTargetConfig.WALKER_MAX_STEP.get()));
    }

    public void draw(ServerLevel in) {
        if (mode != Mode.WALK || !CBCAutoTargetConfig.WALKER_DEBUG.get() || in.getGameTime() % 4 != 0) return;
        for (int i = 0; i < limbs.size(); i++) {
            particle(in, ParticleTypes.HAPPY_VILLAGER, gait.foot(i));
            if (gait.target(i) != null) particle(in, ParticleTypes.FLAME, gait.target(i));
        }
        if (route != null) for (SurfaceRoute.Node n : route.path()) particle(in, ParticleTypes.END_ROD, n.surface());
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
        if (loaded) verify(hull);
        if (held && mode == Mode.WALK) stop();
        long time = level.getGameTime();
        boolean check = time - checked >= CHECK;
        if (check) checked = time;
        if (mode == Mode.STAND) waiting = parts.stream().anyMatch(p -> body(p.id) == null);
        if (check && (mode == Mode.WALK || mode == Mode.STAND && !waiting) && unsupported()) {
            fall("support destroyed");
            return;
        }
        if (mode == Mode.STAND) {
            if (!waiting && !held && (!command.equals(WalkCommand.ZERO) || destination != null) && walker.limbs() != null) {
                if (tilted()) resume(hull, pos, facing, walker.limbs());
                else release(level);
            }
            if (mode == Mode.STAND) {
                pin();
                return;
            }
        }
        if (mode == Mode.IDLE) {
            List<WalkerController.Limb> found = walker.limbs();
            if (found == null) return;
            begin(hull, pos, facing, found);
        }
        if (mode != Mode.PREPARE && mode != Mode.WALK) return;
        if (check) {
            String damage = damage(hull);
            damaged = damage == null ? 0 : damaged + 1;
            if (damaged >= DAMAGE_CHECKS) {
                fall(damage);
                return;
            }
            refresh();
        }
        if (!drive(dt)) {
            if (parts.stream().anyMatch(p -> body(p.id) == null && !unloaded(p.id))) fall("structure body destroyed");
            else stop();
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
        LOG.info("[carry] refused: {}", why);
    }

    private void fall(String why) {
        release(level);
        mode = Mode.REFUSED;
        reason = why;
        LOG.info("[carry] stopped driving: {}", why);
    }

    private void verify(ServerSubLevel hull) {
        loaded = false;
        Part core = parts.stream().filter(p -> p.id.equals(hull.getUniqueId())).findFirst().orElse(null);
        if (core != null && CarryPose.origin(core.world, hull.logicalPose().rotationPoint(), core.anchor).distance(hull.logicalPose().position()) <= FOREIGN) return;
        LOG.info("[carry] foreign saved coordinates dropped");
        parts.clear();
        mode = Mode.IDLE;
        frame = null;
        held = false;
        reason = "";
        foreign = true;
    }

    private boolean unloaded(UUID id) {
        return SubLevelContainer.getContainer(level) instanceof ServerSubLevelContainer c && c.getHoldingChunkMap().getHoldingSubLevel(id) != null;
    }

    private String damage(ServerSubLevel hull) {
        if (parts.stream().anyMatch(p -> body(p.id) == null)) return null;
        for (Limb l : limbs) {
            for (var driver : l.walker.drivers())
                if (!driver.connected()) return "motor disconnected";
            if (SableCompat.getSubLevelForBlock(level, l.walker.foot()) != null && !level.getBlockState(l.walker.foot()).is(ModBlocks.LEG_FOOT.get())) return "foot destroyed";
            if (SableCompat.getSubLevelForBlock(level, l.walker.motors()[0]) != hull) return "leg torn off the hull";
        }
        return null;
    }

    private String overLimit() {
        int bodies = CBCAutoTargetConfig.WALKER_MAX_BODIES.get();
        if (parts.size() > bodies) return "body limit exceeded: " + bodies;
        double mass = 0, most = CBCAutoTargetConfig.WALKER_MAX_MASS.get();
        for (Part p : parts) {
            ServerSubLevel body = body(p.id);
            if (body != null && body.getMassTracker() != null) mass += body.getMassTracker().getMass();
        }
        return most > 0 && mass > most ? "mass limit exceeded: " + most : null;
    }

    private long shape(ServerSubLevel body) {
        var b = body.getPlot().getBoundingBox();
        var m = body.getMassTracker();
        return java.util.Objects.hash(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ(), m == null ? 0 : m.getMass());
    }

    private void refresh() {
        boolean hit = false;
        for (Part p : parts) {
            ServerSubLevel body = body(p.id);
            if (body == null || shape(body) == p.shape) continue;
            double was = p.mass;
            p.points.clear();
            sample(p);
            hit |= p.mass < was;
        }
        if (hit && gait != null) {
            gait.flinch();
            sound(gait.origin(), SoundEvents.IRON_GOLEM_DAMAGE, 0.7f);
        }
        String over = overLimit();
        if (over != null) halt(over);
    }

    private boolean unsupported() {
        int total = 0, supported = 0;
        if (gait != null) {
            for (int i = 0; i < limbs.size(); i++, total++)
                if (gait.swinging(i) ? supported(gait.target(i), gait.targetNormal(i)) : supported(gait.foot(i), gait.normal(i))) supported++;
        } else if (frame != null) {
            for (Tag leg : frame.getList("Legs", Tag.TAG_COMPOUND)) {
                double[] v = read((CompoundTag) leg, 6);
                total++;
                if (supported(new V3(v[0], v[1], v[2]), new V3(v[3], v[4], v[5]))) supported++;
            }
        }
        return supported < Math.min(3, total);
    }

    private boolean supported(V3 foot, V3 normal) {
        V3 c = foot.sub(normal.mul(SOLE));
        if (!level.isLoaded(BlockPos.containing(c.x(), c.y(), c.z()))) return true;
        return level.getBlockCollisions(null, new AABB(c.x() - SOLE, c.y() - SOLE, c.z() - SOLE, c.x() + SOLE, c.y() + SOLE, c.z() + SOLE)).iterator().hasNext();
    }

    private AABB box(Part p, CarryPose.Pose pose) {
        var b = body(p.id).getPlot().getBoundingBox();
        Vector3d min = new Vector3d(Double.MAX_VALUE), max = new Vector3d(-Double.MAX_VALUE), w = new Vector3d();
        for (int i = 0; i < 8; i++) {
            w.set((i & 1) == 0 ? b.minX() : b.maxX() + 1, (i & 2) == 0 ? b.minY() : b.maxY() + 1, (i & 4) == 0 ? b.minZ() : b.maxZ() + 1);
            pose.rot().transform(w.sub(p.anchor)).add(pose.pos());
            min.min(w);
            max.max(w);
        }
        return new AABB(min.x, min.y, min.z, max.x, max.y, max.z);
    }

    private void gather() {
        if (gathered == level.getGameTime()) return;
        gathered = level.getGameTime();
        obstacles.clear();
        AABB around = null;
        Set<UUID> own = new HashSet<>();
        for (Part p : parts) {
            own.add(p.id);
            AABB box = box(p, p.world);
            around = around == null ? box : around.minmax(box);
        }
        if (around == null) return;
        around = around.inflate(REACH);
        SubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container instanceof ServerSubLevelContainer c)
            for (ServerSubLevel other : c.getAllSubLevels()) {
                if (other.isRemoved() || own.contains(other.getUniqueId())) continue;
                var b = other.boundingBox();
                AABB box = new AABB(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ());
                if (box.intersects(around)) obstacles.add(new Obstacle(box, 0));
            }
        for (Entity e : level.getEntitiesOfClass(Entity.class, around, e -> e instanceof LivingEntity && !e.isSpectator() || e instanceof AbstractContraptionEntity)) {
            var on = Sable.HELPER.getTrackingOrVehicleSubLevel(e);
            if (on == null || !own.contains(on.getUniqueId())) obstacles.add(new Obstacle(e.getBoundingBox(), 0));
        }
        for (BlockPos at : BlockPos.betweenClosed(BlockPos.containing(around.minX, around.minY, around.minZ), BlockPos.containing(around.maxX, around.maxY, around.maxZ))) {
            if (!level.isLoaded(at)) continue;
            var state = level.getBlockState(at);
            if (FootProbe.harmful(state)) obstacles.add(new Obstacle(new AABB(at), state.getFluidState().isEmpty() ? MARGIN : 0));
        }
    }

    // ponytail: world boxes of whole bodies overestimate tilted links, and a swinging leg is not swept, so it can clip a creature; upgrade path is oriented box overlap along the arc
    private boolean crowds(Part p, CarryPose.Pose next) {
        if (obstacles.isEmpty()) return false;
        AABB now = box(p, p.world), then = box(p, next);
        for (Obstacle o : obstacles) {
            AABB box = p.leg < 0 ? o.box().inflate(o.margin()) : o.box();
            if (overlap(then, box) > overlap(now, box) + 1e-3) return true;
        }
        return false;
    }

    private static double overlap(AABB a, AABB b) {
        if (!a.intersects(b)) return 0;
        AABB c = a.intersect(b);
        return c.getXsize() * c.getYsize() * c.getZsize();
    }

    private static V3 plot(Direction facing, V3 v) {
        return new V3(v.x() * facing.getStepX() - v.z() * facing.getStepZ(), v.y(), v.x() * facing.getStepZ() + v.z() * facing.getStepX());
    }

    private void begin(ServerSubLevel hull, BlockPos pos, Direction facing, List<WalkerController.Limb> found) {
        Quaterniond tilted = new Quaterniond(hull.logicalPose().orientation());
        Vector3d f = tilted.transform(new Vector3d(facing.getStepX(), 0, facing.getStepZ()));
        f.y = 0;
        if (f.lengthSquared() < 1e-6) {
            refuse("machine faces vertically");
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
                refuse("structure is driven by another block");
                return;
            }
            parts.add(new Part(body.getUniqueId(), new Vector3d(body.logicalPose().rotationPoint()),
                    new CarryPose.Pose(new Vector3d(body.logicalPose().position()), new Quaterniond(body.logicalPose().orientation()))));
        }
        String over = overLimit();
        if (over != null) {
            refuse(over);
            return;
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
                refuse("no ground under a foot");
                return;
            }
            heights[i] = ground[i] - tip.y();
        }
        double height = CarryPose.median(heights);

        double course = Math.atan2(f.z, f.x);
        V3 origin = new V3(soulNow.x, height, soulNow.z);
        LegKinematics[] kin = new LegKinematics[ground.length];
        home = new V3[ground.length];
        V3[] feet = new V3[ground.length];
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
                refuse("foot cannot reach the ground");
                return;
            }
            group[i] = group(w);
            home[i] = new V3(tip.x(), y, tip.z());
            feet[i] = origin.add(WalkGait.turn(home[i], course));
            angles[i] = s.angles();
            int n = limb.from.length;
            for (int j = 0; j < n; j++) {
                limb.from[j] = w.drivers()[j].angle();
                limb.to[j] = s.angles()[j];
            }
            double[] end = limb.angles(1);
            limb.q = end;
            for (int j = 0; j < n; j++) longest = Math.max(longest, Math.abs(end[j] - limb.from[j]) / PREPARE_TURN);
            if (!attach(hull, facing, limb)) {
                refuse("no bodies found for leg " + (i + 1));
                return;
            }
        }

        Vector3d soulThen = new Vector3d(soulNow.x, height, soulNow.z);
        stand = new CarryPose.Pose(new Vector3d(soulThen).sub(upright.transform(new Vector3d(arm))), upright);
        prepare = Math.max(longest, center.distance(stand.pos()) / PREPARE_SPEED);
        for (Part p : parts)
            if (blocked(p, target(p, prepare))) {
                refuse("no room to stand");
                return;
            }

        base = new Quaterniond().rotationY(course).mul(upright);
        gait = new WalkGait(kin, home, group, origin, course, feet, angles,
                CBCAutoTargetConfig.WALKER_SPEED.get(), CBCAutoTargetConfig.WALKER_MAX_STEP.get());
        for (Part p : parts) OWNERS.put(p.id, this);
        disableContacts();
        mode = Mode.PREPARE;
        t = 0;
        drift = 0;
        logAge = 0;
        LOG.info("[carry] {} preparing {} s: bodies {}, in legs {}", pos, prepare, parts.size(), parts.stream().filter(p -> p.leg >= 0).count());
    }

    private static int group(WalkerController.Limb w) {
        LegSlot slot = w.spec().slot();
        return (slot.index() + (slot.side() == Side.RIGHT ? 1 : 0)) & 1;
    }

    private boolean attach(ServerSubLevel hull, Direction facing, Limb limb) {
        WalkerController.Limb w = limb.walker;
        int i = limbs.size(), n = limb.from.length;
        for (int j = 0; j < n; j++) {
            JointSpec spec = w.spec().joints().get(j);
            limb.axes[j] = plot(facing, spec.axis());
            limb.points[j] = plot(facing, spec.point()).add(new V3(arm.x, arm.y, arm.z));
            ServerSubLevel body = w.foot() == null ? null : SableCompat.getSubLevelForBlock(level, j + 1 < n ? w.motors()[j + 1] : w.foot());
            Part part = body == null || body == hull ? null : parts.stream().filter(p -> p.id.equals(body.getUniqueId()) && p.leg < 0).findFirst().orElse(null);
            if (part == null) return false;
            part.leg = i;
            part.joint = j;
        }
        limbs.add(limb);
        return true;
    }

    private boolean tilted() {
        return frame != null && WalkGait.rotate(quaternion(read(frame, 4)), new V3(0, 1, 0)).y() < LEVEL;
    }

    private void resume(ServerSubLevel hull, BlockPos pos, Direction facing, List<WalkerController.Limb> found) {
        ListTag legs = frame.getList("Legs", Tag.TAG_COMPOUND);
        Part core = parts.stream().filter(p -> p.id.equals(hull.getUniqueId())).findFirst().orElse(null);
        reason = "structure changed, cannot resume";
        if (core == null || legs.size() != found.size() || parts.stream().anyMatch(p -> body(p.id) == null || ledByOther(p.id, this))) return;
        Vec3 soul = pos.getCenter();
        arm = new Vector3d(soul.x, soul.y, soul.z).sub(core.anchor);
        for (Part p : parts) {
            p.points.clear();
            sample(p);
            p.rel = CarryPose.relative(core.world, p.world);
            p.leg = -1;
        }
        limbs.clear();
        int n = found.size();
        LegKinematics[] kin = new LegKinematics[n];
        V3[] feet = new V3[n], normals = new V3[n];
        double[][] angles = new double[n][];
        int[] group = new int[n];
        home = new V3[n];
        for (int i = 0; i < n; i++) {
            WalkerController.Limb w = found.get(i);
            Limb limb = new Limb(w);
            double[] v = read(legs.getCompound(i), 9 + limb.from.length);
            feet[i] = new V3(v[0], v[1], v[2]);
            normals[i] = new V3(v[3], v[4], v[5]);
            home[i] = new V3(v[6], v[7], v[8]);
            angles[i] = java.util.Arrays.copyOfRange(v, 9, v.length);
            System.arraycopy(angles[i], 0, limb.from, 0, limb.from.length);
            System.arraycopy(angles[i], 0, limb.to, 0, limb.to.length);
            limb.q = angles[i];
            kin[i] = new LegKinematics(w.spec());
            group[i] = group(w);
            if (!attach(hull, facing, limb)) return;
        }
        Quaterniond rot = quaternion(read(frame, 4));
        base = rot.conjugate(new Quaterniond()).mul(core.world.rot());
        Vector3d origin = core.world.rot().transform(new Vector3d(arm)).add(core.world.pos());
        gait = new WalkGait(kin, home, group, new V3(origin.x, origin.y, origin.z), rot, feet, normals, angles,
                CBCAutoTargetConfig.WALKER_SPEED.get(), CBCAutoTargetConfig.WALKER_MAX_STEP.get());
        unpin();
        for (Part p : parts) OWNERS.put(p.id, this);
        disableContacts();
        reason = "";
        mode = Mode.WALK;
        said = "";
        heard = null;
        LOG.info("[carry] {} resumed from supports", pos);
    }

    private CompoundTag frame() {
        Quaterniond rot = gait.rot();
        CompoundTag tag = write(rot.x, rot.y, rot.z, rot.w);
        ListTag legs = new ListTag();
        for (int i = 0; i < limbs.size(); i++) {
            V3 foot = gait.swinging(i) ? gait.target(i) : gait.foot(i), normal = gait.swinging(i) ? gait.targetNormal(i) : gait.normal(i);
            double[] q = limbs.get(i).q, v = new double[9 + q.length];
            double[] head = {foot.x(), foot.y(), foot.z(), normal.x(), normal.y(), normal.z(), home[i].x(), home[i].y(), home[i].z()};
            System.arraycopy(head, 0, v, 0, 9);
            System.arraycopy(q, 0, v, 9, q.length);
            legs.add(write(v));
        }
        tag.put("Legs", legs);
        return tag;
    }

    private static CompoundTag write(double... values) {
        CompoundTag tag = new CompoundTag();
        for (int i = 0; i < values.length; i++) tag.putDouble("V" + i, values[i]);
        return tag;
    }

    private static double[] read(CompoundTag tag, int n) {
        double[] values = new double[n];
        for (int i = 0; i < n; i++) values[i] = tag.getDouble("V" + i);
        return values;
    }

    private static Quaterniond quaternion(double[] v) {
        return new Quaterniond(v[0], v[1], v[2], v[3]);
    }

    private double progress(double time) {
        double k = Math.max(0, Math.min(1, time / prepare));
        return k * k * (3 - 2 * k);
    }

    private CarryPose.Pose target(Part p, double time) {
        double k = progress(time);
        return pose(p, new CarryPose.Pose(new Vector3d(from.pos()).lerp(stand.pos(), k), new Quaterniond(from.rot()).slerp(stand.rot(), k)));
    }

    private CarryPose.Pose walking(V3 origin, Quaterniond turned) {
        Quaterniond rot = new Quaterniond(turned).mul(base);
        return new CarryPose.Pose(new Vector3d(origin.x(), origin.y(), origin.z()).sub(rot.transform(new Vector3d(arm))), rot);
    }

    private CarryPose.Pose pose(Part p, CarryPose.Pose hull) {
        if (p.leg < 0) return CarryPose.absolute(hull, p.rel);
        Limb l = limbs.get(p.leg);
        return CarryPose.absolute(hull, CarryPose.link(p.rel, l.axes, l.points, l.turned(l.from), l.turned(l.q), p.joint));
    }

    private boolean clear(V3 origin, Quaterniond rot) {
        CarryPose.Pose hull = walking(origin, rot);
        List<WalkGait.Hit> supports = gait.supports();
        return parts.stream().noneMatch(p -> {
            List<WalkGait.Hit> under = p.leg < 0 ? List.of() : supports;
            CarryPose.Pose to = pose(p, hull);
            if (crowds(p, to)) return true;
            int next = hits(p, to, under);
            return next > 0 && next > hits(p, p.world, under);
        });
    }

    private boolean fitsLeg(int i, double[] angles, V3 origin, Quaterniond rot, WalkGait.Hit spot) {
        Limb limb = limbs.get(i);
        double[] was = limb.q;
        limb.q = angles;
        CarryPose.Pose hull = walking(origin, rot);
        List<WalkGait.Hit> supports = new ArrayList<>(gait.supports());
        supports.add(spot);
        boolean free = parts.stream().noneMatch(p -> p.leg == i && hits(p, pose(p, hull), supports) > 0);
        limb.q = was;
        return free;
    }

    private WalkGait.Hit probe(V3 from, V3 to) {
        BlockHitResult hit = FootProbe.surface(level, new Vec3(from.x(), from.y(), from.z()), new Vec3(to.x(), to.y(), to.z()));
        if (hit == null) return null;
        Vec3 at = hit.getLocation();
        Direction side = hit.getDirection();
        return new WalkGait.Hit(new V3(at.x, at.y, at.z), new V3(side.getStepX(), side.getStepY(), side.getStepZ()));
    }

    private void sample(Part p) {
        ServerSubLevel body = body(p.id);
        if (body == null) return;
        var b = body.getPlot().getBoundingBox();
        if (b.minX() > b.maxX()) return;
        p.shape = shape(body);
        p.mass = body.getMassTracker() == null ? 0 : body.getMassTracker().getMass();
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

    // ponytail: nine points per block, so a pane thinner than their spacing can slip through, and anything up to max_step above a supporting face is ignored for legs; upgrade path is an oriented box overlap per block
    private int hits(Part p, CarryPose.Pose pose, List<WalkGait.Hit> supports) {
        int n = 0;
        Vector3d w = new Vector3d();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (Vector3d point : p.points) {
            pose.rot().transform(point, w).add(pose.pos());
            at.set(w.x, w.y, w.z);
            VoxelShape shape = level.getBlockState(at).getCollisionShape(level, at);
            if (shape.isEmpty()) continue;
            var box = shape.bounds().move(at);
            if (box.contains(w.x, w.y, w.z) && !WalkGait.support(new V3(box.minX, box.minY, box.minZ), new V3(box.maxX, box.maxY, box.maxZ),
                    supports, CBCAutoTargetConfig.WALKER_MAX_STEP.get() + SKIN)) n++;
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
            long from = System.nanoTime();
            gather();
            from = mark(0, from);
            boolean routed = route != null && !manual();
            WalkCommand cmd = routed ? route.command(gait.origin(), gait.rot(), !gait.stop().isEmpty()) : command;
            String now = String.format(java.util.Locale.ROOT, "vx=%.0f vz=%.0f omega=%.0f (%s)", cmd.vx(), cmd.vz(), cmd.omega(), routed ? "route" : source);
            if (!now.equals(heard)) {
                heard = now;
                LOG.info("[carry] cmd {}", now);
            }
            from = mark(1, from);
            gait.step(cmd, dt, this::probe, new WalkGait.Room() {
                @Override
                public boolean free(V3 origin, Quaterniond rot) {
                    long start = System.nanoTime();
                    boolean free = clear(origin, rot);
                    mark(4, start);
                    return free;
                }

                @Override
                public boolean leg(int i, double[] angles, V3 origin, Quaterniond rot, WalkGait.Hit spot) {
                    long start = System.nanoTime();
                    boolean fits = fitsLeg(i, angles, origin, rot, spot);
                    mark(4, start);
                    return fits;
                }
            });
            mark(2, from);
            for (int i = 0; i < limbs.size(); i++) {
                Limb l = limbs.get(i);
                l.q = gait.angles(i);
                if (l.air && !gait.swinging(i)) thud(gait.foot(i), gait.normal(i));
                l.air = gait.swinging(i);
            }
            CarryPose.Pose hull = walking(gait.body(), gait.rot());
            for (Part p : parts) p.next = pose(p, hull);
            if (!gait.stop().equals(said)) {
                said = gait.stop();
                LOG.info("[carry] {}", said.isEmpty() ? "moving again" : "stopped: " + said);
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

    private void thud(V3 foot, V3 normal) {
        V3 under = foot.sub(normal.mul(SOLE));
        BlockPos at = BlockPos.containing(under.x(), under.y(), under.z());
        var type = level.getBlockState(at).getSoundType(level, at, null);
        sound(foot, type.getStepSound(), type.getPitch() * 0.6f);
    }

    private void sound(V3 at, SoundEvent sound, float pitch) {
        level.playSound(null, at.x(), at.y(), at.z(), sound, SoundSource.BLOCKS, 1, pitch);
    }

    private long mark(int part, long from) {
        long now = System.nanoTime();
        spent[part] += now - from;
        return now;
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
                LOG.info("[carry] stance taken, drift={}", drift);
                drift = 0;
            }
        } else {
            changed = true;
            if (logAge >= 1) {
                if (CBCAutoTargetConfig.WALKER_DEBUG.get() && (drift > 0.05 || !command.equals(WalkCommand.ZERO) || route != null)) LOG.info("[carry] pos={} drift={} ms: obstacles={} cmd={} gait={} room={} route={}",
                        String.format(java.util.Locale.ROOT, "%.1f %.1f %.1f", gait.origin().x(), gait.origin().y(), gait.origin().z()), String.format(java.util.Locale.ROOT, "%.2f", drift), spent[0] / 1_000_000, spent[1] / 1_000_000, spent[2] / 1_000_000, spent[4] / 1_000_000, spent[3] / 1_000_000);
                java.util.Arrays.fill(spent, 0);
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
        int done = 0;
        for (Part p : parts) {
            ServerSubLevel body = body(p.id);
            if (p.handle != null && p.handle.isValid() || body == null || ledByOther(p.id, this)) continue;
            OWNERS.put(p.id, this);
            Vector3d rp = new Vector3d(body.logicalPose().rotationPoint());
            place(body, CarryPose.origin(p.world, rp, p.anchor), p.world.rot(), new Vector3d(), new Vector3d());
            p.handle = SubLevelPhysicsSystem.get(level).getPipeline().addConstraint(null, body, new FixedConstraintConfiguration(p.world.pos(), p.anchor, p.world.rot()));
            done++;
        }
        if (done == 0) return;
        disableContacts();
        LOG.info("[carry] pinned bodies: {}", done);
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
        if (gait != null) frame = frame();
        limbs.clear();
        route = null;
        damaged = 0;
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
            LOG.info("[carry] released, push {}", push.length());
        }
        mode = Mode.IDLE;
        stop();
        frame = null;
        reason = "";
        held = false;
        waiting = false;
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
        if (held) {
            tag.putBoolean("WalkerHeld", true);
            tag.putString("WalkerWhy", reason);
        }
        CompoundTag now = gait != null ? frame() : frame;
        if (now != null) tag.put(FRAME, now);
    }

    public void load(CompoundTag tag) {
        if (!tag.contains(KEY, Tag.TAG_LIST)) return;
        mode = Mode.IDLE;
        stop();
        frame = tag.contains(FRAME, Tag.TAG_COMPOUND) ? tag.getCompound(FRAME) : null;
        held = tag.getBoolean("WalkerHeld");
        reason = tag.getString("WalkerWhy");
        for (Tag entry : tag.getList(KEY, Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) entry;
            double[] v = new double[10];
            for (int i = 0; i < v.length; i++) v[i] = c.getDouble("V" + i);
            parts.add(new Part(c.getUUID("Id"), new Vector3d(v[0], v[1], v[2]),
                    new CarryPose.Pose(new Vector3d(v[3], v[4], v[5]), new Quaterniond(v[6], v[7], v[8], v[9]))));
        }
        if (!parts.isEmpty()) mode = Mode.STAND;
        loaded = !parts.isEmpty();
    }
}
