package com.yourname.cbcautotarget.walker.terrain;

import com.yourname.cbcautotarget.compat.SableCompat;
import com.yourname.cbcautotarget.walker.core.Lowest;
import com.yourname.cbcautotarget.walker.core.SurfaceRoute;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import com.yourname.cbcautotarget.walker.core.V3;
import dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

public final class FootProbe {
    public record Sole(ServerSubLevel body, Vec3 plot, Vec3 world) {}

    private static final double TIE = 0.05;

    private FootProbe() {}

    public static Vec3 toWorld(ServerSubLevel hull, BlockPos soulPos, Direction facing, V3 p) {
        int fx = facing.getStepX(), fz = facing.getStepZ();
        return SableCompat.toWorldPos(hull, soulPos.getCenter().add(p.x() * fx - p.z() * fz, p.y(), p.x() * fz + p.z() * fx));
    }

    // ponytail: centre of the lowest corners of one foot block (a face when level, an edge or corner when the sole is tilted); upgrade path is several probes over the convex hull of a multi-block sole
    public static Sole sole(ServerLevel level, BlockPos foot) {
        ServerSubLevel body = SableCompat.getSubLevelForBlock(level, foot);
        if (body == null) return null;
        Vec3[] plot = new Vec3[8], world = new Vec3[8];
        double[] y = new double[8];
        for (int k = 0; k < 8; k++) {
            plot[k] = foot.getCenter().add((k & 1) - 0.5, ((k >> 1) & 1) - 0.5, ((k >> 2) & 1) - 0.5);
            world[k] = SableCompat.toWorldPos(body, plot[k]);
            y[k] = world[k].y;
        }
        boolean[] low = Lowest.within(y, TIE);
        Vec3 p = Vec3.ZERO, w = Vec3.ZERO;
        int n = 0;
        for (int k = 0; k < 8; k++)
            if (low[k]) {
                p = p.add(plot[k]);
                w = w.add(world[k]);
                n++;
            }
        return new Sole(body, p.scale(1.0 / n), w.scale(1.0 / n));
    }

    public static double placement(ServerLevel level, Vec3 at, double above, double below) {
        double y = ground(level, at, above, below);
        if (Double.isNaN(y)) return y;
        BlockPos top = BlockPos.containing(at.x, y - 0.01, at.z);
        return hazard(level, top, top.above()) ? Double.NaN : y;
    }

    public static BlockHitResult surface(ServerLevel level, Vec3 from, Vec3 to) {
        BlockHitResult hit = clip(level, from, to);
        if (hit.getType() == HitResult.Type.MISS || hit.isInside()) return null;
        return noFooting(level.getBlockState(hit.getBlockPos())) || harmful(level.getBlockState(hit.getBlockPos().relative(hit.getDirection()))) ? null : hit;
    }

    private static final TagKey<Block> FRAGILE = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("sable", "fragile"));
    private static final double THIN = 0.25;

    public static boolean harmful(BlockState s) {
        return !s.getFluidState().isEmpty() || s.is(FRAGILE) || s.is(Blocks.TNT) || s.is(Blocks.MAGMA_BLOCK) || s.is(Blocks.CACTUS)
                || s.is(BlockTags.CAMPFIRES) || s.is(BlockTags.FIRE) || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.POWDER_SNOW)
                || s.is(Blocks.NETHER_PORTAL) || s.is(Blocks.END_PORTAL) || s.is(Blocks.END_GATEWAY)
                || s.is(Blocks.MOVING_PISTON) || s.is(Blocks.PISTON_HEAD);
    }

    private static boolean noFooting(BlockState s) {
        return harmful(s) || s.is(BlockTags.LEAVES) || s.is(BlockTags.FENCES) || s.is(BlockTags.WALLS) || s.is(BlockTags.FENCE_GATES)
                || s.is(BlockTags.DOORS) || s.is(BlockTags.TRAPDOORS) || s.getBlock() instanceof IronBarsBlock || s.getBlock() instanceof PistonBaseBlock;
    }

    public static int cell(BlockGetter level, BlockPos at, BlockState s) {
        if (noFooting(s)) return SurfaceRoute.AVOID;
        var shape = s.getCollisionShape(level, at);
        return shape.isEmpty() || shape.max(Direction.Axis.Y) <= THIN ? SurfaceRoute.FREE : SurfaceRoute.SOLID;
    }

    private static boolean hazard(ServerLevel level, BlockPos under, BlockPos beside) {
        BlockState floor = level.getBlockState(under), over = level.getBlockState(beside);
        return floor.is(Blocks.MAGMA_BLOCK) || floor.is(Blocks.CACTUS) || floor.is(BlockTags.CAMPFIRES)
                || over.getFluidState().is(FluidTags.LAVA) || over.is(BlockTags.FIRE)
                || over.is(Blocks.SWEET_BERRY_BUSH) || over.is(Blocks.POWDER_SNOW);
    }

    // ponytail: sees only main-level terrain, so ships and other sub-levels are not ground; upgrade path is ignoring just the walker's own sub-levels
    public static double ground(ServerLevel level, Vec3 at, double above, double below) {
        Vec3 from = at.add(0, above, 0);
        BlockHitResult hit = clip(level, from, at.add(0, -below, 0));
        if (hit.getType() == HitResult.Type.MISS) return Double.NaN;
        return hit.isInside() ? from.y : hit.getLocation().y;
    }

    private static BlockHitResult clip(ServerLevel level, Vec3 from, Vec3 to) {
        ClipContext ctx = new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty());
        ((ClipContextExtension) (Object) ctx).sable$setSubLevelIgnoring(s -> true);
        return level.clip(ctx);
    }
}
