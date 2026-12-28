package com.yourname.cbcautotarget.event;

import com.yourname.cbcautotarget.CBCAutoTarget;
import com.yourname.cbcautotarget.blockentity.ControllerBlockEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;

import java.util.Map;
import java.util.WeakHashMap;

@EventBusSubscriber(modid = CBCAutoTarget.MOD_ID, bus = EventBusSubscriber.Bus.GAME)
public final class ShotCalibration {

    private static final Map<Entity, Vec3[]> SPAWNED = new WeakHashMap<>();

    private ShotCalibration() {}

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        Entity e = event.getEntity();
        if (!event.getLevel().isClientSide && !event.loadedFromDisk() && e instanceof AbstractCannonProjectile) {
            SPAWNED.put(e, new Vec3[]{e.position(), e.getDeltaMovement()});
        }
    }

    @SubscribeEvent
    public static void onTick(EntityTickEvent.Post event) {
        Entity e = event.getEntity();
        if (e.level().isClientSide || e.tickCount != 1) return;
        Vec3[] spawn = SPAWNED.remove(e);
        if (spawn == null) return;

        Vec3 before = spawn[1];
        Vec3 after = e.getDeltaMovement();
        double horizontalBefore = before.horizontalDistance();
        double horizontalAfter = after.horizontalDistance();
        if (horizontalBefore < 0.5 || horizontalAfter < 0.5) return;
        if ((before.x * after.x + before.z * after.z) / (horizontalBefore * horizontalAfter) < 0.9999) return;
        double drag = 1.0 - horizontalAfter / horizontalBefore;
        double gravity = after.y - before.y * (1.0 - drag);
        if (drag < -1e-6 || drag > 0.1 || gravity > 1e-6 || gravity < -0.2) return;

        ControllerBlockEntity.recordShot(e.level().dimension(), spawn[0], before,
                Math.min(gravity, 0.0), Math.max(drag, 0.0));
    }
}
