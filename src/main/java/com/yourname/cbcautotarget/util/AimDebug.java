package com.yourname.cbcautotarget.util;

import com.mojang.logging.LogUtils;
import com.yourname.cbcautotarget.CBCAutoTarget;
import com.yourname.cbcautotarget.CBCAutoTargetConfig;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import org.slf4j.Logger;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;

import java.util.Locale;

@EventBusSubscriber(modid = CBCAutoTarget.MOD_ID, bus = EventBusSubscriber.Bus.GAME)
public final class AimDebug {

    public static final Logger LOG = LogUtils.getLogger();
    public static final int INTERVAL = 5;

    private AimDebug() {}

    public static String num(double v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }

    public static String vec(Vec3 v) {
        return "(" + num(v.x) + ", " + num(v.y) + ", " + num(v.z) + ")";
    }

    public static String angles(double yaw, double pitch) {
        return num(yaw) + "/" + num(pitch);
    }

    public static String angles(Vec3 dir) {
        return angles(Math.toDegrees(Math.atan2(-dir.x, dir.z)),
                Math.toDegrees(Math.atan2(dir.y, dir.horizontalDistance())));
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (!event.loadedFromDisk()) log("SHOT spawn", event.getEntity());
    }

    @SubscribeEvent
    public static void onTick(EntityTickEvent.Post event) {
        if (event.getEntity().tickCount == 1) log("SHOT tick1", event.getEntity());
    }

    private static void log(String label, Entity e) {
        if (e.level().isClientSide || !(e instanceof AbstractCannonProjectile) || !CBCAutoTargetConfig.AIM_DEBUG.get()) return;
        Vec3 v = e.getDeltaMovement();
        LOG.info("{} t={} id={} type={} pos={} vel={} speed={} yaw/pitch={}", label, e.level().getGameTime(), e.getId(),
                e.getType().toShortString(), vec(e.position()), vec(v), num(v.length()), angles(v));
    }
}
