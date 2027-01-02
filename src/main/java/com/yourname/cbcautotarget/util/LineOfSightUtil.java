package com.yourname.cbcautotarget.util;

import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

public final class LineOfSightUtil {

    private LineOfSightUtil() {}

    public static boolean hasLineOfSightFromSubLevel(ServerSubLevel subLevel, Vec3 worldMuzzle, Vec3 worldTarget) {
        Vec3 localMuzzle  = worldToLocal(subLevel, worldMuzzle);
        Vec3 localTarget  = worldToLocal(subLevel, worldTarget);
        Level subLevelWorld = subLevel.getLevel();
        return hasLineOfSight(subLevelWorld, localMuzzle, localTarget);
    }

    public static boolean hasLineOfSightToEntityFromSubLevel(ServerSubLevel subLevel,
                                                             Vec3 worldMuzzle,
                                                             Entity target) {
        float h = target.getBbHeight();
        Vec3 wFeet   = target.position().add(0, 0.1,     0);
        Vec3 wCenter = target.position().add(0, h * 0.5, 0);
        Vec3 wHead   = target.position().add(0, h - 0.1, 0);
        return hasLineOfSightFromSubLevel(subLevel, worldMuzzle, wCenter)
                || hasLineOfSightFromSubLevel(subLevel, worldMuzzle, wFeet)
                || hasLineOfSightFromSubLevel(subLevel, worldMuzzle, wHead);
    }

    private static Vec3 worldToLocal(ServerSubLevel subLevel, Vec3 world) {
        var pose = subLevel.logicalPose();

        Vec3 translation = pose.transformPosition(Vec3.ZERO);

        double dx = world.x - translation.x;
        double dy = world.y - translation.y;
        double dz = world.z - translation.z;

        Vector3d colX = new Vector3d(1, 0, 0);
        Vector3d colY = new Vector3d(0, 1, 0);
        Vector3d colZ = new Vector3d(0, 0, 1);
        pose.transformNormal(colX);
        pose.transformNormal(colY);
        pose.transformNormal(colZ);

        double localX = colX.x * dx + colX.y * dy + colX.z * dz;
        double localY = colY.x * dx + colY.y * dy + colY.z * dz;
        double localZ = colZ.x * dx + colZ.y * dy + colZ.z * dz;

        return new Vec3(localX, localY, localZ);
    }

    public static boolean hasLineOfSightToEntity(Level level, Vec3 muzzlePos, Entity target) {
        if (target instanceof LivingEntity le) {
            return hasLineOfSightMulti(level, muzzlePos, le);
        }
        float h = target.getBbHeight();
        Vec3 feet   = target.position().add(0, 0.1,     0);
        Vec3 center = target.position().add(0, h * 0.5, 0);
        Vec3 head   = target.position().add(0, h - 0.1, 0);
        return hasLineOfSight(level, muzzlePos, center)
                || hasLineOfSight(level, muzzlePos, feet)
                || hasLineOfSight(level, muzzlePos, head);
    }

    public static boolean hasLineOfSightMulti(Level level, Vec3 muzzlePos, LivingEntity target) {
        Vec3 feet   = target.position().add(0, 0.1, 0);
        Vec3 center = target.position().add(0, target.getBbHeight() * 0.5, 0);
        Vec3 head   = target.position().add(0, target.getBbHeight() - 0.1, 0);

        return hasLineOfSight(level, muzzlePos, center)
                || hasLineOfSight(level, muzzlePos, feet)
                || hasLineOfSight(level, muzzlePos, head);
    }

    public static boolean hasLineOfSight(Level level, Vec3 from, Vec3 to) {
        return clip(level, from, to).getType() == HitResult.Type.MISS;
    }

    public static HitResult clip(Level level, Vec3 from, Vec3 to) {
        ClipContext ctx = new ClipContext(
                from,
                to,
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                net.minecraft.world.phys.shapes.CollisionContext.empty()
        );
        return level.clip(ctx);
    }

    public static boolean hasLineOfSightToBlock(Level level, Vec3 from, Vec3 to, BlockPos targetBlock) {
        ClipContext ctx = new ClipContext(
                from, to,
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                net.minecraft.world.phys.shapes.CollisionContext.empty());
        HitResult hit = level.clip(ctx);
        if (hit.getType() == HitResult.Type.MISS) return true;
        return hit instanceof BlockHitResult bhr && bhr.getBlockPos().equals(targetBlock);
    }

    public static boolean hasLineOfSightToBlockFromSubLevel(ServerSubLevel subLevel, Vec3 worldMuzzle,
                                                            Vec3 worldTarget, BlockPos targetLocalBlock) {
        return hasLineOfSightToBlock(subLevel.getLevel(),
                worldToLocal(subLevel, worldMuzzle),
                worldToLocal(subLevel, worldTarget),
                targetLocalBlock);
    }
}