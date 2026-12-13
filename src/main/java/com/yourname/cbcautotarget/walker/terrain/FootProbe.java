package com.yourname.cbcautotarget.walker.terrain;

import com.yourname.cbcautotarget.compat.SableCompat;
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

    private FootProbe() {}

    public static Vec3 toWorld(ServerSubLevel hull, BlockPos soulPos, Direction facing, V3 p) {
        int fx = facing.getStepX(), fz = facing.getStepZ();
        return SableCompat.toWorldPos(hull, soulPos.getCenter().add(p.x() * fx - p.z() * fz, p.y(), p.x() * fz + p.z() * fx));
    }

    // ponytail: centre of the lowest face of one foot block; upgrade path is several probes over the convex hull of a multi-block sole
    public static Sole sole(ServerLevel level, BlockPos foot) {
        ServerSubLevel body = SableCompat.getSubLevelForBlock(level, foot);
        if (body == null) return null;
        Sole low = null;
        for (Direction d : Direction.values()) {
            Vec3 plot = foot.getCenter().add(d.getStepX() * 0.5, d.getStepY() * 0.5, d.getStepZ() * 0.5);
            Vec3 world = SableCompat.toWorldPos(body, plot);
            if (low == null || world.y < low.world().y) low = new Sole(body, plot, world);
        }
        return low;
    }

    public static double placement(ServerLevel level, Vec3 at, double above, double below) {
        double y = ground(level, at, above, below);
        if (Double.isNaN(y)) return y;
        BlockPos top = BlockPos.containing(at.x, y - 0.01, at.z);
        BlockState floor = level.getBlockState(top), over = level.getBlockState(top.above());
        boolean bad = floor.is(Blocks.MAGMA_BLOCK) || floor.is(Blocks.CACTUS) || floor.is(BlockTags.CAMPFIRES)
                || over.getFluidState().is(FluidTags.LAVA) || over.is(BlockTags.FIRE)
                || over.is(Blocks.SWEET_BERRY_BUSH) || over.is(Blocks.POWDER_SNOW);
        return bad ? Double.NaN : y;
    }

    // ponytail: sees only main-level terrain, so ships and other sub-levels are not ground; upgrade path is ignoring just the walker's own sub-levels
    public static double ground(ServerLevel level, Vec3 at, double above, double below) {
        Vec3 from = at.add(0, above, 0);
        ClipContext ctx = new ClipContext(from, at.add(0, -below, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty());
        ((ClipContextExtension) (Object) ctx).sable$setSubLevelIgnoring(s -> true);
        BlockHitResult hit = level.clip(ctx);
        if (hit.getType() == HitResult.Type.MISS) return Double.NaN;
        return hit.isInside() ? from.y : hit.getLocation().y;
    }
}
