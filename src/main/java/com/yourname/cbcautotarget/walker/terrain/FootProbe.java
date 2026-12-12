package com.yourname.cbcautotarget.walker.terrain;

import com.yourname.cbcautotarget.ModBlocks;
import com.yourname.cbcautotarget.compat.SableCompat;
import com.yourname.cbcautotarget.walker.core.V3;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

public final class FootProbe {
    private static final double SKIN = 0.05;
    private static final double RANGE = 2;
    private static final double CONTACT = 0.15;
    private static final double SELF_STEP = 0.1;
    private static final int SELF_TRIES = 5;

    public record Probe(double distance, Direction normal, boolean contact) {}

    private static final Probe NONE = new Probe(Double.POSITIVE_INFINITY, Direction.UP, false);

    private FootProbe() {}

    // ponytail: one ray under the lowest sole point; upgrade path is several probes over the convex hull of a multi-block sole (S10)
    public static Probe probe(ServerLevel level, BlockPos soulPos, Direction facing, V3 tip) {
        ServerSubLevel hull = SableCompat.getSubLevelForBlock(level, soulPos);
        if (hull == null) return NONE;
        int fx = facing.getStepX(), fz = facing.getStepZ();
        Vec3 local = soulPos.getCenter().add(tip.x() * fx - tip.z() * fz, tip.y(), tip.x() * fz + tip.z() * fx);
        Vec3 from = SableCompat.toWorldPos(hull, local).add(0, -SKIN, 0);
        for (int i = 0; i < SELF_TRIES; i++) {
            Vec3 start = from.add(0, -i * SELF_STEP, 0);
            BlockHitResult hit = level.clip(new ClipContext(start, from.add(0, -RANGE, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
            if (hit.getType() == HitResult.Type.MISS) return NONE;
            if (level.getBlockState(hit.getBlockPos()).is(ModBlocks.LEG_FOOT.get())) continue;
            double d = SKIN + i * SELF_STEP + (hit.isInside() ? 0 : start.y - hit.getLocation().y);
            return new Probe(d, hit.getDirection(), d <= CONTACT);
        }
        return NONE;
    }
}
